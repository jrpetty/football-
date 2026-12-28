#!/usr/bin/env python3
"""Keep one CI shard's game tests and switch the rest off, in place (the CI checkout is thrown away after).

    python3 tools/ci/shard_gametests.py <shard> <shards> [src/gametest/java]

The game-test classes are dealt out to the shards by their weight (the sum of their tests' timeoutTicks, 100 for a
test that names none), heaviest first, each to the lightest shard so far: so every shard runs about as long, and a
class stays whole on one shard (its batches and its shared set-up together). A short test's timeout is only its
ceiling, so up to CAP ticks it counts in full, plus a fixed cost for its set-up. A long soak (an economy's ten or twenty
days, a town grown for a week) runs at a raised tick rate and does run its days: every tick of its timeout past CAP
counts LONG_RATE of one. (Capped at CAP, as these were till 0.314.0, the soaks weighed as much as a two-minute test:
ent10, ent12 and ent15 went on one shard with lod02 and took 68 minutes, and the next shard ran to its two-hour limit.)
The rate is as measured on CI for 0.314.0: a short test about 550 weight a second, the soaks 0.0006 to 0.0012 seconds a
tick of their timeout (ent15 24 minutes of 1,900,000, lod02 19 of 1,200,000, ent10 10 of 900,000, tdy10 8 of 400,000).
[0.380.0] A test CI has run is weighed by the time it took there (measured_seconds.json beside this, every test of twenty
seconds and more, off 0.379.0's logs); the timeout only speaks for one it has not. And a test of ALONE seconds or more is
dealt out by itself, not with its class: the two thirty-day eras of one class, 69 and 60 minutes, went to one shard with
the timeouts' word for it that they were short, and three shards of ten were cut off with tests never run.
A test outside the shard keeps its method; only its @GameTest annotation goes, its lines kept so stack traces still
point at the right line.
"""
import json
import os
import re
import sys

ANNOTATION = re.compile(r"@GameTest\b(?!\w)")
TIMEOUT = re.compile(r"timeoutTicks\s*=\s*([0-9_]+)")
CAP, SETUP = 6000, 200
# A long test's ticks past CAP, each, of a short test's tick; and weight a second (for the estimate printed).
LONG_RATE, PER_SECOND = 0.45, 550
# Seconds each long test took on CI, by its method; and from how many a test is dealt out on its own.
MEASURED = json.load(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "measured_seconds.json"), encoding="utf-8"))
ALONE = 900
NAME = re.compile(r"\bvoid\s+(\w+)\s*\(")


def annotations(text):
    """Each @GameTest's (start, end), its arguments included however many lines they run to."""
    out, at = [], 0
    for m in ANNOTATION.finditer(text):
        if m.start() < at:
            continue
        k = m.end()
        while k < len(text) and text[k] in " \t":
            k += 1
        end = m.end()
        if k < len(text) and text[k] == "(":
            depth, quote, j = 0, False, k
            while j < len(text):
                c = text[j]
                if c == '"' and text[j - 1] != "\\":
                    quote = not quote
                elif not quote and c == "(":
                    depth += 1
                elif not quote and c == ")":
                    depth -= 1
                    if depth == 0:
                        break
                j += 1
            end = j + 1
        out.append((m.start(), end))
        at = end
    return out


def name(text, span):
    """The method this @GameTest is on."""
    m = NAME.search(text, span[1])
    return m.group(1) if m else ""


def weight(text, spans):
    total = 0
    for s, e in spans:
        took = MEASURED.get(name(text, (s, e)))
        if took is not None:
            total += SETUP + took * PER_SECOND
            continue
        t = TIMEOUT.search(text[s:e])
        ticks = int(t.group(1).replace("_", "")) if t else 100
        total += SETUP + min(CAP, ticks) + LONG_RATE * max(0, ticks - CAP)
    return int(total)


def units(files):
    """What is dealt out: (file, its spans) for each class, and for each very long test of one by itself."""
    out = []
    for p, (text, spans) in files.items():
        alone = [s for s in spans if MEASURED.get(name(text, s), 0) >= ALONE]
        rest = [s for s in spans if s not in alone]
        out += [(p, (s,)) for s in alone]
        if rest:
            out.append((p, tuple(rest)))
    return sorted(out, key=lambda u: (-weight(files[u[0]][0], u[1]), u[0], u[1]))


def main():
    shard, shards = int(sys.argv[1]), int(sys.argv[2])
    root = sys.argv[3] if len(sys.argv) > 3 else "src/gametest/java"
    files = {}
    for r, _, fs in os.walk(root):
        for f in fs:
            if f.endswith(".java"):
                p = os.path.join(r, f)
                text = open(p, encoding="utf-8").read()
                spans = annotations(text)
                if spans:
                    files[p] = (text, spans)
    load = [0] * shards
    mine = {}
    for p, spans in units(files):
        w = weight(files[p][0], spans)
        i = min(range(shards), key=lambda k: (load[k], k))
        load[i] += w
        if i == shard:
            mine.setdefault(p, set()).update(spans)
    kept = 0
    for p, (text, spans) in files.items():
        here = mine.get(p, ())
        kept += len(here)
        if len(here) == len(spans):
            continue
        out, at = [], 0
        for s, e in spans:
            if (s, e) in here:
                continue
            out.append(text[at:s])
            out.append(" " + "\n" * text[s:e].count("\n"))
            at = e
        out.append(text[at:])
        open(p, "w", encoding="utf-8").write("".join(out))
    print("shard %d of %d: %d classes, %d tests, weight %d, some %d minutes (shards: %s)"
          % (shard, shards, len(mine), kept, load[shard], load[shard] / PER_SECOND / 60,
             ", ".join("%d (%dm)" % (w, w / PER_SECOND / 60) for w in load)))
    print("  " + ", ".join(sorted(os.path.basename(p)[:-5] for p in mine)))


if __name__ == "__main__":
    main()
