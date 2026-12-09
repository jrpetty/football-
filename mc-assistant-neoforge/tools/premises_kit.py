#!/usr/bin/env python3
"""
The kit the bigger premises are drawn with (tools/premises_design.py): a building as a grid of the legend's
characters (Blueprints.java), and the pieces a builder puts together by rule rather than by hand: footings, walls
laid course by course from an elevation, floors with their ring beams, roofs worked out from a height map (gables,
hips, cross gables and dormers, their gable ends and cheeks walled in where the roof leaves them open), lamps hung
under ceilings, and the drawing written out in the game's format.

Coordinates are the game's: x across (right +), y the layer (0 is the ground floor, -1 the footing), z depth (toward
the back +, the front and the door at the most negative z). A drawing is written with every layer the same odd width
and depth so its middle row and column are the building's centre line (Blueprints.flush).
"""
import os

HERE = os.path.dirname(os.path.abspath(__file__))
OUT_DIR = os.path.join(HERE, "..", "src", "main", "resources", "data", "mc_assistant", "blueprints")

ROOFISH = set("^v<>nu{}_=R")
# What a builder stands on or a lamp hangs from: whole blocks of the legend.
SOLID = set("#FwSZfWRL-|TU123QKMNyo$AOdCc()")
UP = {"B": "^", "F": "v", "L": "<", "R": ">"}          # a roof stair by the way it rises (its back to the ridge)


class Building:
    def __init__(self, name, hw, hd):
        self.name, self.hw, self.hd = name, hw, hd
        self.g = {}
        self.header = []

    # ------------------------------------------------------------------ cells

    def inside(self, x, z):
        return -self.hw <= x <= self.hw and -self.hd <= z <= self.hd

    def set(self, x, y, z, c):
        if not self.inside(x, z):
            raise ValueError("%s: (%d,%d,%d) '%s' is off the lot (±%d, ±%d)" % (self.name, x, y, z, c, self.hw, self.hd))
        if c in ". ":
            self.g.pop((x, y, z), None)
        else:
            self.g[(x, y, z)] = c

    def get(self, x, y, z):
        return self.g.get((x, y, z), ".")

    def fill(self, x0, x1, y0, y1, z0, z1, c):
        for x in range(min(x0, x1), max(x0, x1) + 1):
            for y in range(min(y0, y1), max(y0, y1) + 1):
                for z in range(min(z0, z1), max(z0, z1) + 1):
                    self.set(x, y, z, c)

    def plan(self, y, text, x0=None, z1=None):
        """A layer (or part of one) drawn as text: rows from the back (top) to the front, one character a block. ' ' and
        '?' leave a cell as it is, '.' clears it, anything else is set. Placed with its top-left at (x0, z1)."""
        rows = [r for r in text.split("\n")]
        while rows and not rows[0].strip():
            rows.pop(0)
        while rows and not rows[-1].strip():
            rows.pop()
        indent = min((len(r) - len(r.lstrip()) for r in rows if r.strip()), default=0)
        rows = [r[indent:] for r in rows]
        x0 = -self.hw if x0 is None else x0
        z1 = self.hd if z1 is None else z1
        for i, row in enumerate(rows):
            for j, c in enumerate(row):
                if c in " ?":
                    continue
                self.set(x0 + j, y, z1 - i, c)

    # ------------------------------------------------------------------ the shell

    def footing(self, x0, x1, z0, z1, y=-1, edge="F", inner="f"):
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                self.set(x, y, z, edge if x in (x0, x1) or z in (z0, z1) else inner)

    def run_x(self, z, x0, y0, cols, legend):
        """An elevation along x (a front or back wall) at depth z: one column a character from x0 rightward, each column
        its legend's courses from y0 upward ('.' clears, ' ' leaves)."""
        for j, ch in enumerate(cols):
            if ch == " ":
                continue
            for k, c in enumerate(legend[ch]):
                if c != " ":
                    self.set(x0 + j, y0 + k, z, c)

    def run_z(self, x, z0, y0, cols, legend):
        """An elevation along z (a side wall) at x: one column a character from the front (z0) toward the back."""
        for j, ch in enumerate(cols):
            if ch == " ":
                continue
            for k, c in enumerate(legend[ch]):
                if c != " ":
                    self.set(x, y0 + k, z0 + j, c)

    def floor(self, y, x0, x1, z0, z1, corner="L", along_x="-", along_z="|", inner="f", holes=()):
        """A floor laid on its ring beam: the beam round the walls' line, boards inside (holes left for a stair)."""
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                if (x, z) in holes:
                    self.set(x, y, z, ".")
                    continue
                ex, ez = x in (x0, x1), z in (z0, z1)
                c = corner if ex and ez else along_x if ez else along_z if ex else inner
                if c:
                    self.set(x, y, z, c)

    # ------------------------------------------------------------------ the roof

    def roof(self, parts, wall="W", windows=(), ridge_slab=True, open_cells=()):
        """A roof over the parts, each (kind, x0, x1, z0, z1, eaves, over): kind 'x' a gable whose ridge runs along x,
        'z' one whose ridge runs along z, 'hip' sloping on all four sides; x0..z1 its walls' line; eaves the layer of the
        ceiling it sits on; over how far it reaches past the walls. The height of each column is the highest any part
        gives it; a stair the right way up goes at that height, its back to the ridge (a slab along the ridge itself).
        Then every cell under the roof and over a ceiling is the roof space, and where that space is open to the air (a
        gable end, a dormer's face and cheeks) it is walled with `wall`; `windows` are cells walled with a window
        instead. Returns the height map {(x, z): layer}."""
        h, how = {}, {}
        for p in parts:
            kind, x0, x1, z0, z1, eaves, over = p
            X0, X1, Z0, Z1 = x0 - over, x1 + over, z0 - over, z1 + over
            for x in range(X0, X1 + 1):
                for z in range(Z0, Z1 + 1):
                    dx0, dx1, dz0, dz1 = x - X0, X1 - x, z - Z0, Z1 - z
                    if kind == "x":
                        d = min(dz0, dz1)
                        way = "B" if dz0 < dz1 else "F" if dz1 < dz0 else None
                    elif kind == "z":
                        d = min(dx0, dx1)
                        way = "R" if dx0 < dx1 else "L" if dx1 < dx0 else None
                    else:
                        d = min(dx0, dx1, dz0, dz1)
                        cand = [(dz0, "B"), (dz1, "F"), (dx0, "R"), (dx1, "L")]
                        best = min(c[0] for c in cand)
                        ways = [w for v, w in cand if v == best]
                        # a hip's ridge (two opposite faces level) has no way; a corner takes the first
                        if ("B" in ways and "F" in ways) or ("L" in ways and "R" in ways):
                            way = None
                        else:
                            way = ways[0]
                    hh = eaves + d
                    if hh > h.get((x, z), -99) or (hh == h.get((x, z)) and how.get((x, z)) is None):
                        h[(x, z)] = hh
                        how[(x, z)] = way
        for (x, z), hh in h.items():
            if (x, z) in open_cells:
                continue
            way = how[(x, z)]
            if way is None:
                self.set(x, hh, z, "_" if ridge_slab else "R")
            else:
                self.set(x, hh, z, UP[way])
        self.wall_roof_space(parts, h, how, wall, windows)
        return h

    def wall_roof_space(self, parts, h, how, wall, windows):
        base = {}
        for p in parts:
            kind, x0, x1, z0, z1, eaves, over = p
            for x in range(x0, x1 + 1):
                for z in range(z0, z1 + 1):
                    base[(x, z)] = max(base.get((x, z), -99), eaves)

        def roofspace(x, y, z):
            return (x, z) in base and base[(x, z)] < y < h.get((x, z), -99)

        step = {"B": (0, 1), "F": (0, -1), "L": (-1, 0), "R": (1, 0)}
        todo = []
        for (x, z), b in base.items():
            for y in range(b + 1, h.get((x, z), b)):
                if self.get(x, y, z) != ".":
                    continue
                exposed = False
                for nx, nz in ((x + 1, z), (x - 1, z), (x, z + 1), (x, z - 1)):
                    c = self.get(x, y, nz if nx == x else z) if False else self.get(nx, y, nz)
                    if c in SOLID or c in "G":
                        continue
                    if roofspace(nx, y, nz):
                        continue
                    if c in "^v<>" and h.get((nx, nz)) == y:
                        w = how.get((nx, nz))
                        if w and (nx + step[w][0], nz + step[w][1]) == (x, z):
                            continue                                  # the stair's back is to us
                    exposed = True
                    break
                if exposed:
                    todo.append((x, y, z))
        for (x, y, z) in todo:
            self.set(x, y, z, "G" if (x, y, z) in windows else wall)

    # ------------------------------------------------------------------ lamps

    def lamps(self, y, spots):
        """Lanterns hung at layer y from what is over them, at each (x, z)."""
        for x, z in spots:
            above = self.get(x, y + 1, z)
            if above not in SOLID and above not in ROOFISH and above not in "PG":
                raise ValueError("%s: a lamp at (%d,%d,%d) has nothing over it to hang from ('%s')" % (self.name, x, y, z, above))
            self.set(x, y, z, "j")

    # ------------------------------------------------------------------ writing it out

    def extent(self):
        xs = [k[0] for k in self.g]
        zs = [k[2] for k in self.g]
        gx = [k[0] for k in self.g if k[1] <= 0]
        gz = [k[2] for k in self.g if k[1] <= 0]
        return (max(abs(min(gx)), abs(max(gx))), max(abs(min(gz)), abs(max(gz))),
                max(abs(min(xs)), abs(max(xs))), max(abs(min(zs)), abs(max(zs))))

    def door_side(self):
        """The side of its first door onto the street, as BlueprintSoundnessTest.doorSide finds it: the doors in the
        outer walls, lowest first, then the furthest back, then the leftmost."""
        xs = [k[0] for k in self.g]
        zs = [k[2] for k in self.g]
        outer = []
        for (x, y, z), c in self.g.items():
            if c not in "D8Y7":
                continue
            if c in "D8":
                fwd, back = self.get(x, y, z - 1), self.get(x, y, z + 1)
                side = "front" if c == "D" else "back"
            else:
                side = "right" if c == "Y" else "left"
            outer.append((y, -z, x, side, c))
        best = None
        for y, nz, x, side, c in sorted(outer):
            # out in the open: nothing drawn on the street side of it, to the drawing's edge
            z = -nz
            if c == "D":
                free = all(self.get(x, y, k) == "." for k in range(min(zs), z))
            elif c == "8":
                free = all(self.get(x, y, k) == "." for k in range(z + 1, max(zs) + 1))
            elif c == "Y":
                free = all(self.get(k, y, z) == "." for k in range(x + 1, max(xs) + 1))
            else:
                free = all(self.get(k, y, z) == "." for k in range(min(xs), x))
            if free:
                return side
        return "none"

    def size(self):
        xs = [k[0] for k in self.g]
        zs = [k[2] for k in self.g]
        ys = [k[1] for k in self.g]
        return max(xs) - min(xs) + 1, max(zs) - min(zs) + 1, max(ys) - min(ys) + 1

    def write(self, out_dir=OUT_DIR):
        ys = sorted({k[1] for k in self.g})
        lines = ["# " + l if l else "#" for l in self.header]
        lines.append("# Rows run from the back of the building (top) to the front (bottom, the door).")
        lines.append("name " + self.name)
        for y in range(ys[0], ys[-1] + 1):
            lines.append("layer %d" % y)
            for z in range(self.hd, -self.hd - 1, -1):
                lines.append("".join(self.get(x, y, z) for x in range(-self.hw, self.hw + 1)))
        path = os.path.join(out_dir, self.name + ".txt")
        with open(path, "w", encoding="utf-8") as f:
            f.write("\n".join(lines) + "\n")
        return path

    def count(self):
        """The working parts, as the business mechanics count them."""
        n = {"counter": 0, "cask": 0, "chest": 0, "table": 0, "seat": 0, "oven": 0, "smoker": 0, "brewing": 0, "bed": 0,
             "bench": 0, "cauldron": 0, "anvil": 0, "lectern": 0, "shelf": 0, "loom": 0, "grindstone": 0}
        for (x, y, z), c in self.g.items():
            if c == "Q":
                n["cask"] += 1
                if self.get(x, y + 1, z) == ".":
                    n["counter"] += 1
            elif c in "Cc()":
                n["chest"] += 1
            elif c in "U123":
                n["oven"] += 1
            elif c == "M":
                n["smoker"] += 1
            elif c == "I":
                n["brewing"] += 1
            elif c in "Bb[]":
                n["bed"] += 1
            elif c == "T":
                n["bench"] += 1
            elif c == "&":
                n["cauldron"] += 1
            elif c == "a":
                n["anvil"] += 1
            elif c in "r456":
                n["lectern"] += 1
            elif c == "K":
                n["shelf"] += 1
            elif c == "N":
                n["loom"] += 1
            elif c == "V":
                n["grindstone"] += 1
            elif c == "P" and self.get(x, y + 1, z) == "X":
                # a table: a post with a cloth, and the chairs that face it
                n["table"] += 1
                for (dx, dz, ch) in ((-1, 0, "<"), (1, 0, ">"), (0, 1, "^"), (0, -1, "v")):
                    if self.get(x + dx, y, z + dz) == ch:
                        n["seat"] += 1
        return n
