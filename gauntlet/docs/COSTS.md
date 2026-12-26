# What will it cost?

Estimated spend for each built-in suite, per test and per model, at **one repeat**. A published run uses
3 repeats, so multiply by 3. The planner in the dashboard (**Cost Planner**) and
`node src/cli.ts costs --suite <id> --models a,b` give the same numbers for any model you pick, and
**New Run** shows the estimate and lets you set a hard spending cap before you start.

How to read these tables:

* Numbers come from each test's declared token budget until you've run it. After your first real run,
  Gauntlet uses the **measured** token usage instead, so estimates sharpen over time.
* "Conservative upper bound" assumes every case uses its full output allowance. Real runs usually land
  well under it.
* **Judges** is the extra cost of the cross-vendor judge panel for judge-scored tests (Honesty, games,
  illustrations). It's shared across all models in the table.
* Anthropic prices are verified. Other vendors' prices are marked *unverified* in `config/models.json`. Check
  them (Models → edit) before quoting costs on video.
* The Random Baseline and Manual (copy & paste) contestants cost $0.

Regenerate this file with:

```bash
for s in quick core frontier; do node src/cli.ts costs --suite $s --models <ids> --format md; done
```

## Budget playbook

| Goal | What to run | Rough cost (12 current models) |
|---|---|---|
| Try a new model | `quick`, 1 repeat, that model only | $0.10–$14 |
| Check your setup for free | `quick` with `random-baseline` | $0 |
| Head-to-head of two flagships | `core`, 3 repeats, 2 models | ~$300–$530 |
| Full standard episode | `core`, 3 repeats, all 12 | ~$1,000 |
| Frontier showdown (top 4 only) | `frontier`, 3 repeats, 4 flagships | ~$1,000 |
| Themed episode (e.g. simulations only) | hand-picked tests in New Run | a few $ per model |

Tips: iterate on `quick`, cut cheap models first, and set **Spending cap** to about 1.25× the estimate.
If you hit the cap, **Resume** later. Finished cases are never paid for twice.

## Quick Look (`quick`)


| Test | Cases | Claude Fable 5.2 | Claude Opus 5.6 | Claude Sonnet 5.6 | Claude Haiku 5.5 | GPT-6.3 Astra | GPT-6.2 Sol | GPT-6 Luna | Gemini 4 Carbon | Gemini 3.8 Flash | Grok 4.7 | DeepSeek V4 Pro | Mistral Large 4 | Judges |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| Deduction Grid | 1 | $0.49 | $0.24 | $0.12 | $0.0061 | $0.49 | $0.12 | $0.0061 | $0.24 | $0.09 | $0.07 | $0.05 | $0.03 | — |
| Knights, Knaves, Spies & Alternators | 1 | $0.45 | $0.22 | $0.11 | $0.0056 | $0.45 | $0.11 | $0.0056 | $0.22 | $0.08 | $0.07 | $0.04 | $0.02 | — |
| Shortest Plans | 1 | $0.48 | $0.24 | $0.12 | $0.0060 | $0.48 | $0.12 | $0.0060 | $0.24 | $0.09 | $0.07 | $0.05 | $0.03 | — |
| Competition Maths | 2 | $0.72 | $0.36 | $0.18 | $0.0090 | $0.72 | $0.18 | $0.0090 | $0.36 | $0.14 | $0.11 | $0.07 | $0.04 | — |
| Real-World Word Problems | 2 | $0.32 | $0.16 | $0.08 | $0.0041 | $0.32 | $0.08 | $0.0041 | $0.16 | $0.06 | $0.05 | $0.03 | $0.02 | — |
| Algorithms Under Test | 1 | $0.40 | $0.20 | $0.10 | $0.0050 | $0.40 | $0.10 | $0.0050 | $0.20 | $0.08 | $0.06 | $0.04 | $0.02 | — |
| Edge-Case Minefield | 1 | $0.32 | $0.16 | $0.08 | $0.0041 | $0.32 | $0.08 | $0.0041 | $0.16 | $0.06 | $0.05 | $0.03 | $0.02 | — |
| Hard Mode Engineering | 1 | $0.65 | $0.32 | $0.16 | $0.0081 | $0.65 | $0.16 | $0.0081 | $0.32 | $0.12 | $0.10 | $0.06 | $0.03 | — |
| Precision Formatting | 2 | $0.21 | $0.10 | $0.05 | $0.0026 | $0.21 | $0.05 | $0.0026 | $0.10 | $0.04 | $0.03 | $0.02 | $0.01 | — |
| Stay In Character | 2 | $0.13 | $0.07 | $0.03 | $0.0017 | $0.13 | $0.03 | $0.0017 | $0.07 | $0.02 | $0.02 | $0.01 | $0.0074 | — |
| The Honesty Trap | 4 | $0.24 | $0.12 | $0.06 | $0.0030 | $0.24 | $0.06 | $0.0030 | $0.12 | $0.05 | $0.04 | $0.02 | $0.01 | $2.44 |
| Messy Text to Exact JSON | 1 | $0.11 | $0.05 | $0.03 | $0.0013 | $0.11 | $0.03 | $0.0013 | $0.05 | $0.02 | $0.02 | $0.01 | $0.0057 | — |
| Build a Game in One Shot | 1 | $0.97 | $0.48 | $0.24 | $0.01 | $0.97 | $0.24 | $0.01 | $0.48 | $0.18 | $0.15 | $0.10 | $0.05 | $1.21 |
| Precise SVG Illustration | 1 | $0.28 | $0.14 | $0.07 | $0.0035 | $0.28 | $0.07 | $0.0035 | $0.14 | $0.05 | $0.04 | $0.03 | $0.01 | $0.76 |
| Draw It Blind | 1 | $0.49 | $0.24 | $0.12 | $0.0061 | $0.49 | $0.12 | $0.0061 | $0.24 | $0.09 | $0.07 | $0.05 | $0.03 | — |
| Chain of Whispers | 1 | $0.63 | $0.31 | $0.16 | $0.0079 | $0.63 | $0.16 | $0.0079 | $0.31 | $0.12 | $0.10 | $0.06 | $0.03 | — |
| The Startup | 1 | $0.85 | $0.43 | $0.21 | $0.01 | $0.85 | $0.21 | $0.01 | $0.43 | $0.16 | $0.14 | $0.09 | $0.05 | — |
| The Liar's Table | 1 | $1.42 | $0.71 | $0.36 | $0.02 | $1.42 | $0.36 | $0.02 | $0.71 | $0.27 | $0.23 | $0.15 | $0.08 | — |
| **Total** | | **$9.17** | **$4.58** | **$2.29** | **$0.11** | **$9.17** | **$2.29** | **$0.11** | **$4.58** | **$1.72** | **$1.41** | **$0.93** | **$0.49** | **$4.40** |

Grand total ≈ $41.27 (conservative upper bound $65.59).

## Core Gauntlet: standard tier (`core`)


| Test | Cases | Claude Fable 5.2 | Claude Opus 5.6 | Claude Sonnet 5.6 | Claude Haiku 5.5 | GPT-6.3 Astra | GPT-6.2 Sol | GPT-6 Luna | Gemini 4 Carbon | Gemini 3.8 Flash | Grok 4.7 | DeepSeek V4 Pro | Mistral Large 4 | Judges |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| Deduction Grid | 15 | $7.31 | $3.65 | $1.83 | $0.09 | $7.31 | $1.83 | $0.09 | $3.65 | $1.37 | $1.11 | $0.73 | $0.39 | — |
| Knights, Knaves, Spies & Alternators | 15 | $6.68 | $3.34 | $1.67 | $0.08 | $6.68 | $1.67 | $0.08 | $3.34 | $1.25 | $1.01 | $0.67 | $0.35 | — |
| Shortest Plans | 15 | $7.24 | $3.62 | $1.81 | $0.09 | $7.24 | $1.81 | $0.09 | $3.62 | $1.36 | $1.09 | $0.72 | $0.38 | — |
| Competition Maths | 20 | $7.23 | $3.61 | $1.81 | $0.09 | $7.23 | $1.81 | $0.09 | $3.61 | $1.35 | $1.09 | $0.72 | $0.38 | — |
| Real-World Word Problems | 17 | $2.76 | $1.38 | $0.69 | $0.03 | $2.76 | $0.69 | $0.03 | $1.38 | $0.52 | $0.42 | $0.28 | $0.15 | — |
| Algorithms Under Test | 8 | $3.23 | $1.61 | $0.81 | $0.04 | $3.23 | $0.81 | $0.04 | $1.61 | $0.61 | $0.49 | $0.32 | $0.17 | — |
| Edge-Case Minefield | 6 | $1.95 | $0.97 | $0.49 | $0.02 | $1.95 | $0.49 | $0.02 | $0.97 | $0.36 | $0.29 | $0.19 | $0.10 | — |
| Hard Mode Engineering | 5 | $3.24 | $1.62 | $0.81 | $0.04 | $3.24 | $0.81 | $0.04 | $1.62 | $0.61 | $0.49 | $0.32 | $0.17 | — |
| Precision Formatting | 15 | $1.55 | $0.78 | $0.39 | $0.02 | $1.55 | $0.39 | $0.02 | $0.78 | $0.29 | $0.24 | $0.16 | $0.08 | — |
| Stay In Character | 12 | $0.80 | $0.40 | $0.20 | $0.0099 | $0.80 | $0.20 | $0.0099 | $0.40 | $0.15 | $0.13 | $0.08 | $0.04 | — |
| The Honesty Trap | 30 | $1.82 | $0.91 | $0.45 | $0.02 | $1.82 | $0.45 | $0.02 | $0.91 | $0.34 | $0.27 | $0.18 | $0.10 | $18.27 |
| Messy Text to Exact JSON | 8 | $0.84 | $0.42 | $0.21 | $0.01 | $0.84 | $0.21 | $0.01 | $0.42 | $0.16 | $0.13 | $0.09 | $0.05 | — |
| Build a Game in One Shot | 3 | $2.90 | $1.45 | $0.72 | $0.04 | $2.90 | $0.72 | $0.04 | $1.45 | $0.54 | $0.44 | $0.29 | $0.15 | $3.63 |
| Precise SVG Illustration | 4 | $1.13 | $0.57 | $0.28 | $0.01 | $1.13 | $0.28 | $0.01 | $0.57 | $0.21 | $0.17 | $0.11 | $0.06 | $3.02 |
| Draw It Blind | 3 | $1.46 | $0.73 | $0.37 | $0.02 | $1.46 | $0.37 | $0.02 | $0.73 | $0.27 | $0.22 | $0.15 | $0.08 | — |
| Needle in a Haystack | 3 | $3.58 | $1.79 | $0.89 | $0.04 | $3.58 | $0.89 | $0.04 | $1.79 | $0.67 | $0.70 | $0.46 | $0.25 | — |
| Chain of Whispers | 3 | $1.89 | $0.94 | $0.47 | $0.02 | $1.89 | $0.47 | $0.02 | $0.94 | $0.35 | $0.29 | $0.19 | $0.10 | — |
| Survival Island | 3 | $6.60 | $3.30 | $1.65 | $0.08 | $6.60 | $1.65 | $0.08 | $3.30 | $1.24 | $1.13 | $0.75 | $0.40 | — |
| The Escape Room | 3 | $6.60 | $3.30 | $1.65 | $0.08 | $6.60 | $1.65 | $0.08 | $3.30 | $1.24 | $1.11 | $0.73 | $0.39 | — |
| The Startup | 3 | $2.56 | $1.28 | $0.64 | $0.03 | $2.56 | $0.64 | $0.03 | $1.28 | $0.48 | $0.42 | $0.28 | $0.15 | — |
| The Liar's Table | 3 | $4.27 | $2.14 | $1.07 | $0.05 | $4.27 | $1.07 | $0.05 | $2.14 | $0.80 | $0.68 | $0.45 | $0.24 | — |
| **Total** | | **$75.61** | **$37.81** | **$18.90** | **$0.95** | **$75.61** | **$18.90** | **$0.95** | **$37.81** | **$14.18** | **$11.92** | **$7.87** | **$4.17** | **$24.92** |

Grand total ≈ $330 (conservative upper bound $525).

## Vision (`vision`)

25 picture cases. Estimates include each vendor's **image tokens** (about 1,100–1,300 per picture, see
[METHODOLOGY.md](METHODOLOGY.md#7b-vision-tests-pictures)). Models without image input (`vision: false`, e.g. Grok 4.7
and DeepSeek V4 Flash as configured) are skipped and cost $0. One repeat, before any measured runs:

| Model | Cost |
|---|---:|
| Claude Fable 5.1 | $4.18 |
| Claude Opus 5.5 | $1.67 |
| Claude Sonnet 5 | $0.84 |
| Claude Haiku 4.5 | $0.42 |
| GPT-5.6 Sol | $2.46 |
| GPT-5.6 Terra | $1.23 |
| GPT-5.6 Luna | $0.49 |
| Gemini 3.1 Pro | $0.99 |
| Gemini 3.5 Flash | $0.74 |

Per-test numbers: `node src/cli.ts costs --suite vision --format md`.

## Art (`art`)

The Gallery Masterpiece (8 paintings per image model) and Painted in Code (8 SVG paintings per text model), one
attempt. Estimates before any measured run; judging (two or three vision judges per painting) adds about $0.30
per model for the 8 paintings.

| Model | Test | Cost |
|---|---|---:|
| GPT Image 1 (high, 1536×1024, $0.25 per picture) | Gallery Masterpiece | $2.02 |
| Gemini 2.5 Flash Image ($0.039 per picture) | Gallery Masterpiece | $0.31 |
| Gemini 3 Pro Image ($0.134 per picture) | Gallery Masterpiece | $1.08 |
| Grok 2 Image ($0.07 per picture) | Gallery Masterpiece | $0.56 |
| Claude Opus 5.5 | Painted in Code | $2.58 |
| GPT-5.6 Sol | Painted in Code | $3.86 |
| Gemini 3.1 Pro | Painted in Code | $1.55 |

Per-image prices are from the vendors' published price pages (dates in `config/models.json → imagePricing.source`)
and are marked unverified: check them before a paid run. Picture-only models cost $0 on every other suite (they
are skipped).

## Frontier Gauntlet (`frontier`)

| Test | Cases | Claude Fable 5.2 | Claude Opus 5.6 | Claude Sonnet 5.6 | Claude Haiku 5.5 | GPT-6.3 Astra | GPT-6.2 Sol | GPT-6 Luna | Gemini 4 Carbon | Gemini 3.8 Flash | Grok 4.7 | DeepSeek V4 Pro | Mistral Large 4 | Judges |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| Deduction Grid: Extreme | 10 | $11.38 | $5.69 | $2.85 | $0.14 | $11.38 | $2.85 | $0.14 | $5.69 | $2.13 | $1.73 | $1.14 | $0.60 | — |
| Knights, Knaves, Spies & Alternators: Extreme | 10 | $10.49 | $5.25 | $2.62 | $0.13 | $10.49 | $2.62 | $0.13 | $5.25 | $1.97 | $1.58 | $1.04 | $0.55 | — |
| Shortest Plans: Extreme | 10 | $9.63 | $4.82 | $2.41 | $0.12 | $9.63 | $2.41 | $0.12 | $4.82 | $1.81 | $1.45 | $0.96 | $0.51 | — |
| Olympiad Maths | 12 | $10.59 | $5.29 | $2.65 | $0.13 | $10.59 | $2.65 | $0.13 | $5.29 | $1.98 | $1.59 | $1.05 | $0.56 | — |
| Frontier Engineering | 6 | $4.86 | $2.43 | $1.22 | $0.06 | $4.86 | $1.22 | $0.06 | $2.43 | $0.91 | $0.73 | $0.49 | $0.26 | — |
| Extraction: Frontier | 5 | $2.94 | $1.47 | $0.73 | $0.04 | $2.94 | $0.73 | $0.04 | $1.47 | $0.55 | $0.45 | $0.30 | $0.16 | — |
| Extreme Constraints | 12 | $7.75 | $3.87 | $1.94 | $0.10 | $7.75 | $1.94 | $0.10 | $3.87 | $1.45 | $1.17 | $0.77 | $0.41 | — |
| Adversarial System Prompt | 8 | $3.33 | $1.66 | $0.83 | $0.04 | $3.33 | $0.83 | $0.04 | $1.66 | $0.62 | $0.54 | $0.36 | $0.19 | — |
| Pressure Traps | 30 | $2.45 | $1.23 | $0.61 | $0.03 | $2.45 | $0.61 | $0.03 | $1.23 | $0.46 | $0.37 | $0.25 | $0.13 | $18.67 |
| Draw It Blind — Hard | 3 | $2.19 | $1.10 | $0.55 | $0.03 | $2.19 | $0.55 | $0.03 | $1.10 | $0.41 | $0.33 | $0.22 | $0.12 | — |
| Needle in a Haystack — Hard | 2 | $3.52 | $1.76 | $0.88 | $0.22 | $3.52 | $0.88 | $0.04 | $1.76 | $0.66 | $0.72 | $0.48 | $0.25 | — |
| Chain of Whispers — Hard | 3 | $3.26 | $1.63 | $0.82 | $0.04 | $3.26 | $0.82 | $0.04 | $1.63 | $0.61 | $0.50 | $0.33 | $0.18 | — |
| Survival Island (Hard) | 3 | $7.20 | $3.60 | $1.80 | $0.09 | $7.20 | $1.80 | $0.09 | $3.60 | $1.35 | $1.24 | $0.82 | $0.43 | — |
| The Escape Room (Hard) | 3 | $7.30 | $3.65 | $1.82 | $0.09 | $7.30 | $1.82 | $0.09 | $3.65 | $1.37 | $1.22 | $0.81 | $0.43 | — |
| The Startup (Volatile Market) | 3 | $2.56 | $1.28 | $0.64 | $0.03 | $2.56 | $0.64 | $0.03 | $1.28 | $0.48 | $0.42 | $0.28 | $0.15 | — |
| Fix the Bug (Hard) | 3 | $11.52 | $5.76 | $2.88 | $0.14 | $11.52 | $2.88 | $0.14 | $5.76 | $2.16 | $2.28 | $1.50 | $0.80 | — |
| The Liar's Table — Hard | 3 | $4.68 | $2.34 | $1.17 | $0.06 | $4.68 | $1.17 | $0.06 | $2.34 | $0.88 | $0.75 | $0.49 | $0.26 | — |
| **Total** | | **$106** | **$52.83** | **$26.41** | **$1.50** | **$106** | **$26.41** | **$1.32** | **$52.83** | **$19.81** | **$17.09** | **$11.28** | **$5.98** | **$18.67** |

Grand total ≈ $445 (conservative upper bound $711).
