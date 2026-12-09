#!/usr/bin/env python3
"""
The base premises, polished in place: base_polish.py [names...]

Each base drawing keeps its footprint and every part it has; only the dress of its outer walls changes, so that it
sits beside its _large and _grand: the ground courses of its outer walls become rough stone (a plinth, 'w', what any
town has from its first quarry) where they were plain wall, and the front wall over them takes an upright post in its
middle (the timber frame the larger tiers carry). Run once over a drawing; running it again changes nothing.

Superseded by tools/base_design.py, which draws the bases afresh with their plinths and timbers (this pass over them
changes nothing).
"""
import os
import sys

DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "data", "mc_assistant",
                   "blueprints")
BASES = "shop store restaurant cafe tavern inn bakery brewery smithy workshop bank postoffice auction tradingpost market".split()
WALLISH = set("WLwSZGD8Y7")


def polish(name):
    path = os.path.join(DIR, name + ".txt")
    lines = open(path, encoding="utf-8").read().split("\n")
    layers, cur = {}, None
    for i, line in enumerate(lines):
        if line.startswith("layer "):
            cur = int(line[6:].strip())
            layers[cur] = []
        elif cur is not None and line and not line.startswith("#"):
            layers[cur].append(i)
    ground = [lines[i] for i in layers.get(0, [])]
    cells = [(r, c) for r, row in enumerate(ground) for c, ch in enumerate(row) if ch in WALLISH]
    if not cells:
        return 0
    r0, r1 = min(r for r, c in cells), max(r for r, c in cells)
    c0, c1 = min(c for r, c in cells), max(c for r, c in cells)
    roofed = min([y for y, idx in layers.items() if y >= 2 and any(ch in "^v<>_" for i in idx for ch in lines[i])] or [99])
    changed = 0
    for y, idx in layers.items():
        if y < 0 or y >= roofed:
            continue
        for r, i in enumerate(idx):
            row = list(lines[i])
            for c, ch in enumerate(row):
                edge = (r in (r0, r1) and c0 <= c <= c1) or (c in (c0, c1) and r0 <= r <= r1)
                if not edge or ch != "W":
                    continue
                if y <= 1:
                    row[c] = "w"
                    changed += 1
                elif r == r1 and c == (c0 + c1) // 2:
                    row[c] = "L"
                    changed += 1
            lines[i] = "".join(row)
    open(path, "w", encoding="utf-8").write("\n".join(lines))
    return changed


if __name__ == "__main__":
    for n in sys.argv[1:] or BASES:
        print(n, polish(n))
