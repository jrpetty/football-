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


MIRROR = str.maketrans("()<>{}23[]Y7Ji56", ")(><}{32][7YiJ65")


def sym(left, mid):
    """A row drawn by its left half and its middle: the right half the left's mirror (chests, chairs, stoves and
    doors turned to face the other way)."""
    return left + mid + left[::-1].translate(MIRROR)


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
        rows = [r[indent:].rstrip() for r in rows]
        widths = {len(r) for r in rows if r}
        if len(widths) > 1:
            raise ValueError("%s layer %d: plan rows of different widths %s:\n%s" % (self.name, y, sorted(widths),
                             "\n".join("%2d %s" % (len(r), r) for r in rows)))
        x0 = -self.hw if x0 is None else x0
        z1 = self.hd if z1 is None else z1
        for i, row in enumerate(rows):
            for j, c in enumerate(row):
                if c in " ?":
                    continue
                self.set(x0 + j, y, z1 - i, c)

    def squeeze(self, drop_x=(), drop_z=()):
        """Take out whole columns (the x's in drop_x) and rows (the z's in drop_z) of what is drawn so far, closing up
        what is beyond each toward the middle: how a drawing made for a wider lot is brought onto a narrower one. Done
        before the roof, which is then drawn over the closed-up walls. Afterward m(x) and mz(z) give where a place of
        the old drawing went."""
        def mapper(drop):
            drop = set(drop)
            def f(v):
                if v in drop:
                    return None
                n = sum(1 for d in drop if (0 < d < v) or (v < d < 0))
                return v - n if v > 0 else v + n
            return f
        fx, fz = mapper(drop_x), mapper(drop_z)
        old = self.g
        self.g = {}
        for (x, y, z), c in old.items():
            nx, nz = fx(x), fz(z)
            if nx is not None and nz is not None:
                self.g[(nx, y, nz)] = c
        self.m, self.mz = fx, fz
        if hasattr(self, "rails"):
            self.rails = [(fx(x), y, fz(z)) for (x, y, z) in self.rails if fx(x) is not None and fz(z) is not None]

    def shift(self, dx=0, dz=0):
        """Move everything drawn so far over by (dx, dz): to centre a drawing on its lot."""
        self.g = {(x + dx, y, z + dz): c for (x, y, z), c in self.g.items()}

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

    def roof(self, parts, wall="W", windows=(), ridge_slab=True, open_cells=(), cap=None, flat="R"):
        """A roof over the parts, each (kind, x0, x1, z0, z1, eaves, over): kind 'x' a gable whose ridge runs along x,
        'z' one whose ridge runs along z, 'hip' sloping on all four sides; x0..z1 its walls' line; eaves the layer of the
        ceiling it sits on; over how far it reaches past the walls. The height of each column is the highest any part
        gives it; a stair the right way up goes at that height, its back to the ridge (a slab along the ridge itself).
        Then every cell under the roof and over a ceiling is the roof space, and where that space is open to the air (a
        gable end, a dormer's face and cheeks) it is walled with `wall`; `windows` are cells walled with a window
        instead. Returns the height map {(x, z): layer}."""
        h, how = {}, {}
        for p in parts:
            kind, x0, x1, z0, z1, eaves, over = p[:7]
            pcap = p[8] if len(p) > 8 else cap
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
                    if pcap is not None and hh >= pcap:
                        way = "flat" if hh > pcap or way is None else way
                        hh = pcap
                    if hh > h.get((x, z), -99) or (hh == h.get((x, z)) and how.get((x, z)) is None):
                        h[(x, z)] = hh
                        how[(x, z)] = way
        for (x, z), hh in h.items():
            if (x, z) in open_cells:
                continue
            way = how[(x, z)]
            if way == "flat":
                self.set(x, hh, z, flat)
            elif way is None:
                self.set(x, hh, z, "_" if ridge_slab else "R")
            else:
                self.set(x, hh, z, UP[way])
        self.wall_roof_space(parts, h, how, wall, windows)
        return h

    def wall_roof_space(self, parts, h, how, wall, windows):
        base = {}
        for p in parts:
            kind, x0, x1, z0, z1, eaves, over = p[:7]
            floor = p[7] if len(p) > 7 and p[7] is not None else eaves
            for x in range(x0, x1 + 1):
                for z in range(z0, z1 + 1):
                    base[(x, z)] = max(base.get((x, z), -99), floor)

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
                    c = self.get(nx, y, nz)
                    if c in SOLID or c in "G":
                        continue
                    if roofspace(nx, y, nz):
                        continue
                    if c in "^v<>" and h.get((nx, nz)) == y:
                        w = how.get((nx, nz))
                        if w in step and (nx + step[w][0], nz + step[w][1]) == (x, z):
                            continue                                  # the stair's back is to us
                    exposed = True
                    break
                if exposed:
                    todo.append((x, y, z))
        for (x, y, z) in todo:
            self.set(x, y, z, "G" if (x, y, z) in windows else wall)

    def chimney(self, x0, x1, z0, z1, y0, top):
        """A brick stack over (x0..x1, z0..z1) from layer y0 up through whatever roof is there to `top`, its last
        course dressed stone (the cap)."""
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                for y in range(y0, top + 1):
                    self.set(x, y, z, "S" if y == top else "Z")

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
        """The side of its first door onto the street, as BlueprintSoundnessTest.doorSide finds it: of the doors one side
        of which is got to from round the lot with every door shut, the lowest, then the furthest back, then the
        leftmost; the side its open-air side is on."""
        outside = walk(self, doors_open=False)
        steps = {"D": (0, 1), "8": (0, -1), "Y": (1, 0), "7": (-1, 0)}
        doors = sorted(((y, -z, x, c) for (x, y, z), c in self.g.items() if c in steps))
        for y, nz, x, c in doors:
            z = -nz
            s = steps[c]
            for p in ((x - s[0], y, z - s[1]), (x + s[0], y, z + s[1])):
                if p in outside:
                    ox, oz = p[0] - x, p[2] - z
                    return "front" if oz < 0 else "back" if oz > 0 else "left" if ox < 0 else "right"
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


# ============================================================================ how a folk walks it, and how it is lit
# (as BlueprintSoundnessTest reads a drawing: kept in step with it, so a design can be lit before the test runs)

FULLISH = set("#FwSZfWRL-|O") | set("TU123QKMNyo$Am")
BLOCKS = set("#FwSZfWRL-|^v<>nu{}_=szkd")                 # the legend's Part.BLOCK marks
LOW_STAIR = set("^v<>k")
HIGH_STAIR = set("nu{}")
LOW_SLAB = set("_sz")
HIGH_SLAB = set("=")
POSTISH = set("PG")
THIN = set("gD8Y79!0")
SMALL = set("t*X")
LANTERNS = set("lj")
LADDERS = set("HJi")
WATERS = set("~")
FURN = set("Cc()Bb[]r456EIVa&ehd")      # chests, beds, lecterns, stands... ('d' soil counts as a whole block below)


def shape(c):
    if c == ".":
        return "AIR"
    if c == "d":
        return "FULL"
    if c in FULLISH:
        return "FULL"
    if c in LOW_STAIR:
        return "LOW_STAIR"
    if c in HIGH_STAIR:
        return "HIGH_STAIR"
    if c in LOW_SLAB:
        return "LOW_SLAB"
    if c in HIGH_SLAB:
        return "HIGH_SLAB"
    if c in POSTISH:
        return "POST"
    if c in THIN:
        return "THIN"
    if c in SMALL:
        return "SMALL"
    if c in LANTERNS:
        return "LANTERN"
    if c in LADDERS:
        return "LADDER"
    if c in WATERS:
        return "WATER"
    return "FURNITURE"


def _floor(s):
    return s in ("FULL", "LOW_STAIR", "LOW_SLAB", "HIGH_STAIR", "HIGH_SLAB")


def _passable(s):
    return s in ("AIR", "SMALL", "THIN", "LADDER")


def _shape_at(b, x, y, z):
    c = b.g.get((x, y, z))
    if c is None:
        return "FULL" if y < 0 else "AIR"
    return shape(c)


def stand(b, x, y, z, doors_open=True):
    if not doors_open and (b.g.get((x, y, z)) in DOORS or (b.g.get((x, y - 1, z)) in DOORS and (x, y, z) not in b.g)):
        return False
    feet, head = _shape_at(b, x, y, z), _shape_at(b, x, y + 1, z)
    if not _passable(feet) or not _passable(head):
        return False
    if feet == "LADDER" or _shape_at(b, x, y - 1, z) == "LADDER":
        return True
    return _floor(_shape_at(b, x, y - 1, z))


DOORS = set("D8Y7")


def walk(b, doors_open=True):
    xs = [k[0] for k in b.g]
    zs = [k[2] for k in b.g]
    ys = [k[1] for k in b.g]
    x0, x1, z0, z1, top = min(xs) - 2, max(xs) + 2, min(zs) - 2, max(zs) + 2, max(ys) + 2
    seen = set()
    todo = []
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if x not in (x0, x1) and z not in (z0, z1):
                continue
            if stand(b, x, 0, z, doors_open):
                seen.add((x, 0, z))
                todo.append((x, 0, z))
    while todo:
        x, h, z = todo.pop()
        nxt = []
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            nx, nz = x + dx, z + dz
            if nx < x0 or nx > x1 or nz < z0 or nz > z1:
                continue
            nxt.append((nx, h, nz))
            if _passable(_shape_at(b, x, h + 2, z)):
                nxt.append((nx, h + 1, nz))
            for down in (1, 2, 3):
                if not _passable(_shape_at(b, nx, h - down + 1, nz)) or not _passable(_shape_at(b, nx, h - down + 2, nz)):
                    break
                nxt.append((nx, h - down, nz))
        if _shape_at(b, x, h, z) == "LADDER" or _shape_at(b, x, h + 1, z) == "LADDER":
            nxt.append((x, h + 1, z))
        if _shape_at(b, x, h, z) == "LADDER" or _shape_at(b, x, h - 1, z) == "LADDER":
            nxt.append((x, h - 1, z))
        for q in nxt:
            if q[1] < -1 or q[1] > top or q in seen:
                continue
            if stand(b, *q, doors_open=doors_open):
                seen.add(q)
                todo.append(q)
    return seen


def _lets_light(b, x, y, z):
    c = b.g.get((x, y, z))
    if c is None:
        return y >= 0
    if c == "G" or c == "O":
        return True
    s = shape(c)
    return s not in ("FULL", "LOW_STAIR", "HIGH_STAIR", "LOW_SLAB", "HIGH_SLAB")


def light(b):
    xs = [k[0] for k in b.g]
    zs = [k[2] for k in b.g]
    ys = [k[1] for k in b.g]
    X0, X1, Z0, Z1, Y0, Y1 = min(xs) - 3, max(xs) + 3, min(zs) - 3, max(zs) + 3, min(ys) - 1, max(ys) + 3
    lit = {}
    todo = []
    for (x, y, z), c in b.g.items():
        l = 15 if c in "ljh" else 14 if c == "t" else 0
        if l:
            lit[(x, y, z)] = l
            todo.append((x, y, z, l))
    import collections
    q = collections.deque(todo)
    while q:
        x, y, z, l = q.popleft()
        if l <= 1:
            continue
        for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
            nx, ny, nz = x + dx, y + dy, z + dz
            if nx < X0 or nx > X1 or nz < Z0 or nz > Z1 or ny < Y0 or ny > Y1:
                continue
            if not _lets_light(b, nx, ny, nz):
                continue
            if lit.get((nx, ny, nz), 0) >= l - 1:
                continue
            lit[(nx, ny, nz)] = l - 1
            q.append((nx, ny, nz, l - 1))
    return lit


def covered(b, x, y, z, top):
    for yy in range(y + 2, top + 1):
        s = _shape_at(b, x, yy, z)
        if s not in ("AIR", "SMALL", "LANTERN", "LADDER"):
            return True
    return False


WALLISH = set("GO") | set("WLSZFw#-|")
ROOFISH_STYLE = set("^v<>nu{}_=R")


def ring(b):
    """The columns the walls of the ground storey stand in, under the lowest roof course at layer 2 or over (as the
    test's ring())."""
    eaves = min([y for (x, y, z), c in b.g.items() if y >= 2 and c in ROOFISH_STYLE] or [max(k[1] for k in b.g) + 1])
    out = set()
    for (x, y, z), c in b.g.items():
        if 0 <= y < eaves and (c in WALLISH or c == "j" or c in "D8Y7"):
            if c == "j":
                continue
            out.add((x, z))
    return out


def within(rng, x, z):
    l = r = f = bk = False
    for (rx, rz) in rng:
        if rz == z and rx < x:
            l = True
        if rz == z and rx > x:
            r = True
        if rx == x and rz < z:
            f = True
        if rx == x and rz > z:
            bk = True
    return l and r and f and bk


def footing_box(b):
    xs = [x for (x, y, z) in b.g if y == -1]
    zs = [z for (x, y, z) in b.g if y == -1]
    return min(xs), max(xs), min(zs), max(zs)


def dark_cells(b, want=8, box=False):
    """Every place a folk walks indoors (on a floor, a roof over it) with less than `want` light: the test's dark rooms,
    near enough (inside here is "under a roof, within the building's footprint")."""
    reach = walk(b)
    lit = light(b)
    top = max(k[1] for k in b.g)
    rng = ring(b)
    x0, x1, z0, z1 = footing_box(b)
    out = []
    for (x, y, z) in reach:
        if not covered(b, x, y, z, top):
            continue
        # indoors: on the ground, inside the ground storey's walls; upstairs (or with box) anywhere over the footing,
        # as the soundness test and the game's look-over both have it for a floor walled round over an open storey
        if not (x0 <= x <= x1 and z0 <= z <= z1 if (box or y >= 2) else within(rng, x, z)):
            continue
        under = b.g.get((x, y - 1, z))
        # on a floor of the building (boards, stone, a step, a chair's seat), as the test has it; not on furniture
        if under is None or under not in BLOCKS or not _floor(shape(under)):
            continue
        if _shape_at(b, x, y, z) == "LADDER":
            continue
        if max(lit.get((x, y, z), 0), lit.get((x, y + 1, z), 0)) < want:
            out.append((x, y, z))
    return out


def door_lamps(b):
    """A lamp by every door onto the street (the test's lit doorways): hung just inside it, over the way in, where
    there is none within two places of its step."""
    outside = walk(b, doors_open=False)
    added = []
    for (x, y, z), c in list(b.g.items()):
        if c not in "D8Y7":
            continue
        s = {"D": (0, 1), "8": (0, -1), "Y": (1, 0), "7": (-1, 0)}[c]
        before, behind = (x - s[0], y, z - s[1]), (x + s[0], y, z + s[1])
        # a street door: one side of it got to from round the lot with every door shut
        out = before if before in outside else behind if behind in outside else None
        if out is None:
            continue
        inn = behind if out == before else before
        lit = False
        for (lx, ly, lz), lc in b.g.items():
            if lc not in "ljth" or ly < y - 1 or ly > y + 3:
                continue
            if abs(lx - out[0]) <= 2 and abs(lz - out[2]) <= 2:
                lit = True
            if abs(lx - inn[0]) + abs(lz - inn[2]) <= 1:
                lit = True
        if lit:
            continue
        for ly in (y + 3, y + 2):
            if b.get(inn[0], ly, inn[2]) == "." and (b.get(inn[0], ly + 1, inn[2]) in SOLID):
                b.set(inn[0], ly, inn[2], "j")
                added.append((inn[0], ly, inn[2]))
                break
    return added


def auto_lamps(b, want=8, limit=40, box=False):
    """Lanterns hung under the ceilings until no floor walked indoors is dark: each time over the darkest place left,
    or as near it as a lantern will hang (from a whole block or a beam, over a body's head). Returns the lamps added."""
    added = door_lamps(b)
    for _ in range(limit):
        dark = dark_cells(b, want, box)
        if not dark:
            break
        lit = light(b)
        dark.sort(key=lambda p: (max(lit.get(p, 0), lit.get((p[0], p[1] + 1, p[2]), 0)), p[1], p[2], p[0]))
        placed = False
        for (x, y, z) in dark:
            for dx, dz in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1), (1, 1), (-1, -1), (1, -1), (-1, 1)):
                cx, cz = x + dx, z + dz
                cy = y + 2
                while cy < y + 8 and b.get(cx, cy, cz) == ".":
                    cy += 1
                above = b.get(cx, cy, cz)
                if above not in SOLID and above not in ("^", "v", "<", ">", "_"):
                    continue
                ly = cy - 1
                if ly < y + 2 or b.get(cx, ly, cz) != "." or b.get(cx, ly - 1, cz) in "jl":
                    continue
                b.set(cx, ly, cz, "j")
                added.append((cx, ly, cz))
                placed = True
                break
            if placed:
                break
        if not placed:
            raise ValueError("%s: dark at %s and nowhere to hang a lamp" % (b.name, dark[:5]))
    return added


def stair(b, x, z, y0, way, n, under="W", rail=True):
    """A straight stair of n steps rising toward `way` (B, F, L, R) from (x, y0, z), solid under every step; returns the
    cells of the floor above to leave open for the headroom (the last step is in that floor itself). With `rail`, a
    rail at the head of the well over the second step (the one drop deep enough to hurt)."""
    step = {"B": (0, 1), "F": (0, -1), "L": (-1, 0), "R": (1, 0)}[way]
    holes = []
    for k in range(n):
        cx, cz = x + step[0] * k, z + step[1] * k
        b.set(cx, y0 + k, cz, UP[way])
        for y in range(y0, y0 + k):
            b.set(cx, y, cz, under)
        if 1 <= k <= n - 2:
            holes.append((cx, cz))
    if rail and n >= 3:
        b.rails = getattr(b, "rails", []) + [(x + step[0], y0 + n, z + step[1])]
    return holes


def put_rails(b):
    for (x, y, z) in getattr(b, "rails", []):
        b.set(x, y, z, "P")


def guard_holes(b, keep=()):
    """A rail round every hole in an upper floor that a folk walking past would fall three or more down (a stair's
    well, an atrium's gallery): on the floor at the hole's edge, never on the `keep` cells (a stair's head)."""
    reach = walk(b)
    rails = set()
    ys = sorted({k[1] for k in b.g})
    xs = [k[0] for k in b.g]
    zs = [k[2] for k in b.g]
    for y in ys:
        if y < 1:
            continue
        for x in range(min(xs), max(xs) + 1):
            for z in range(min(zs), max(zs) + 1):
                s = _shape_at(b, x, y, z)
                if not _passable(s) or s == "LADDER" or not _passable(_shape_at(b, x, y + 1, z)):
                    continue
                yy = y
                while yy > min(ys) - 1 and _passable(_shape_at(b, x, yy, z)) and _shape_at(b, x, yy, z) != "LADDER":
                    yy -= 1
                if _shape_at(b, x, yy, z) == "LADDER" or y - yy < 3:
                    continue
                for nx, nz in ((x + 1, z), (x - 1, z), (x, z + 1), (x, z - 1)):
                    if b.get(nx, y, nz) in ("f",) and (nx, y + 1, nz) in reach and (nx, y + 1, nz) not in keep:
                        rails.add((nx, y + 1, nz))
    for (x, y, z) in rails:
        if b.get(x, y, z) == ".":
            b.set(x, y, z, "P")
    return rails


def street_door(b):
    """The street door the game takes for a tier (TownLife.fittings): of the doors on the lowest floor, the one
    furthest to the front, and of those the first drawn (back rows first, then left to right)."""
    doors = [(y, z, x) for (x, y, z), c in b.g.items() if c in "D8Y7"]
    y0 = min(d[0] for d in doors)
    low = [d for d in doors if d[0] == y0]
    zmin = min(d[1] for d in low)
    x = min(d[2] for d in low if d[1] == zmin)
    return x, y0, zmin


def check_tags(b):
    """Each counter's price tag (Cafe.priceTag: on its side toward the street door) has its cell free and a customer can
    come up to it. Returns what is wrong."""
    dx0, dy0, dz0 = street_door(b)
    reach = walk(b)
    bad = []
    for (x, y, z), c in b.g.items():
        if c != "Q" or b.get(x, y + 1, z) != ".":
            continue
        ddx, ddz = dx0 - x, dz0 - z
        fx, fz = x, z
        if abs(ddz) >= abs(ddx):
            fz += 1 if ddz >= 0 else -1
        else:
            fx += 1 if ddx >= 0 else -1
        if b.get(fx, y, fz) != ".":
            bad.append(((x, y, z), "tag cell (%d,%d) holds '%s'" % (fx, fz, b.get(fx, y, fz))))
        elif y <= 1 and (fx, y, fz) not in reach and (fx, y - 1, fz) not in reach:
            bad.append(((x, y, z), "nobody can come up to its tag side"))
    return bad


def load(name, out_dir=OUT_DIR):
    """A drawing read back from its file (for counting a base building's parts)."""
    cells = {}
    layer, rows = None, []

    def flush():
        depth = len(rows)
        width = max((len(r) for r in rows), default=0)
        for i, row in enumerate(rows):
            for j, c in enumerate(row):
                if c not in ". ":
                    cells[(j - (width - 1) // 2, layer, (depth - 1) // 2 - i)] = c

    for raw in open(os.path.join(out_dir, name + ".txt"), encoding="utf-8"):
        line = raw.rstrip()
        if line.startswith("#") or not line.strip() or line.startswith("name "):
            continue
        if line.startswith("layer "):
            if layer is not None:
                flush()
            layer, rows = int(line[6:].strip()), []
            continue
        rows.append(line)
    if layer is not None:
        flush()
    hw = max(abs(k[0]) for k in cells)
    hd = max(abs(k[2]) for k in cells)
    b = Building(name, hw, hd)
    b.g = cells
    return b
