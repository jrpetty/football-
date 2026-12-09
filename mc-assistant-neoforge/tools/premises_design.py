#!/usr/bin/env python3
"""
The bigger premises: every trading business's two larger tiers, drawn by code (tools/premises_kit.py) into
data/mc_assistant/blueprints/<base>_large.txt and <base>_grand.txt.

    premises_design.py [names...]     write the drawings (all of them, or the named ones) and print each one's parts

The tiers are a contract with the business mechanics: a base drawing (about eleven by eleven) stays as it is; a
_large is at most seventeen across and seventeen deep, two storeys; a _grand at most twenty-five across and
twenty-three deep, two to four storeys; and each holds strictly more of its trade's working parts than the tier under
it (counters, tables and chairs, ovens, brewing stands, beds, stock). What a block is for is the legend's
(Blueprints.java): the material is whatever the town has gathered, so the larger tiers lean on dressed stone ('S'),
brick ('Z') and glass ('G') where a base building is timber, and say so in their header.
"""
import os
import sys

from premises_kit import Building

DESIGNS = {}


def design(fn):
    DESIGNS[fn.__name__] = fn
    return fn


# ============================================================================ the shop

@design
def shop_large():
    """A double-fronted shop of two storeys: brick below with stone quoins and a display window either side of the
    door, a jettied timber storey above on carved brackets, a front gable over the door and a chimney up the end."""
    b = Building("shop_large", 8, 8)
    b.header = [
        "The large shop: a double-fronted shop of two storeys on a stone footing, for a shop that has outgrown its one",
        "room. Brick below with stone quoins, a display window either side of the door (stone stall-risers under the",
        "glass, a lit cask in each window), a jettied timber storey above on carved brackets with window boxes, a front",
        "gable over the door with its own window, and a brick chimney up the left end. Inside, the sales floor: two",
        "counters of casks across the room (each with room in front for its price tag and its customer), the stock",
        "behind them on shelves (casks two high, chests), a cask by each side wall; through the partition the stockroom",
        "(chests, casks, the hands' bench), the back door for deliveries and the stair up. Upstairs a second sales room",
        "with two more counters and its shelves, and at the back the keeper's room over the shop (bed, chest, stove,",
        "the stock book on its lectern, a shelf of books). Lanterns hung under every ceiling.",
        "Footprint: 17 wide x 16 deep (walls 15 x 13, the upper storey jettied a block over the street, eaves and",
        "chimney round it); two storeys and a roof, 19 layers.",
        "Needs: brick and dressed stone (the ground storey), glass, logs and planks (the upper storey and the roof).",
    ]
    # ---- the footing, a step to the door, the chimney's foot
    b.footing(-7, 7, -6, 6)
    b.set(0, -1, -7, "k")
    # ---- the ground storey: brick, stone quoins, the shop front
    L0 = {"q": "SSSS", "Z": "ZZZS", "w": "SGGS", "d": "D.ZS", "g": "ZGGS", "8": "8.ZS"}
    b.run_x(-6, -7, 0, "qwwwwwZdZwwwwwq", L0)                     # the front
    b.run_x(6, -7, 0, "qZgZ8ZZZZZZZZgq", L0)                      # the back, the delivery door
    b.run_z(-7, -5, 0, "ZggZZZZZZgZ", L0)                         # the left side (z -5..5)
    b.run_z(7, -5, 0, "ZggZZZZZZgZ", L0)                          # the right side
    # ---- the floor over the ground storey, jettied a block over the street; brackets under the jetty
    b.floor(4, -7, 7, -7, 6, holes={(2, 5), (3, 5), (4, 5)})
    for x in (-7, -4, -2, 2, 4, 7):
        b.set(x, 3, -7, "n")
    # ---- the upper storey: timber framing, the front a block out
    L1 = {"L": "LLLL", "g": "WGGW", "W": "WWWW"}
    b.run_x(-7, -7, 5, "LggLgLgggLgLggL", L1)
    b.run_x(6, -7, 5, "LggLgWLWgLWWggL", L1)
    b.run_z(-7, -6, 5, "ggLggLgWLWWg", L1)                        # z -6..5
    b.run_z(7, -6, 5, "ggLggLgWLgWg", L1)
    for x in (-6, -5, -1, 0, 1, 5, 6):                            # window boxes under the front windows
        b.set(x, 5, -8, "d")
        b.set(x, 6, -8, "*")
    # ---- the ceiling over the upper storey, and the roof: a gable along the front, a cross gable over the door
    b.floor(9, -7, 7, -7, 6)
    b.roof([("x", -7, 7, -7, 6, 9, 1), ("z", -4, 4, -7, 0, 9, 1)],
           windows={(0, 11, -7), (-1, 11, -7), (1, 11, -7), (0, 12, -7)})
    # ---- the chimney up the left end (the keeper's stove is against it)
    for z in (3, 4):
        b.set(-8, -1, z, "F")
        for y in range(0, 18):
            b.set(-8, y, z, "Z")
    # ---- the ground floor: the sales floor, the partition, the stockroom
    b.plan(0, """
        ?CCC.QQ.......?
        ?............T?
        ?)...........Q?
        ?WWWWWWDWWWWWW?
        ?CQQC.....CQQC?
        ?.............?
        ?.QQQQ...QQQQ.?
        ?.............?
        ?Q...........Q?
        ?Q...........Q?
        ?.Q.Q.....Q.Q.?
    """, x0=-7, z1=5)
    for k in range(5):                                            # the stair up the back wall, solid under each step
        b.set(1 + k, k, 5, ">")
        for y in range(k):
            b.set(1 + k, y, 5, "W")
    for x in (-5, -4, 4, 5):
        b.set(x, 1, 1, "Q")                                       # casks two high on the shelves
    for x in (-2, -1):
        b.set(x, 1, 5, "Q")
    for y in (1, 2, 3):                                           # the partition, up to the ceiling
        for x in range(-6, 7):
            if not (x == 0 and y == 1):
                b.set(x, y, 2, "W")
    for x in (-5, -3, 3, 5):                                      # lit casks in the windows
        b.set(x, 1, -5, "l")
    # ---- upstairs: the second sales room, the corridor, the keeper's room
    b.plan(5, """
        ?KKC..W.P.....?
        ?3..B.W.PPP...?
        ?6....Y.......?
        ?WWWWWWDWWWWWW?
        ?CQQC.....CQQC?
        ?.............?
        ?.QQQQ...QQQQ.?
        ?.............?
        ?.............?
        ?.............?
        ?.............?
        ?Q...........Q?
    """, x0=-7, z1=5)
    for y in (6, 7, 8):
        for x in range(-6, 7):
            if not (x == 0 and y == 6):
                b.set(x, y, 2, "W")
        for z in (3, 4, 5):
            if not (z == 3 and y == 6):
                b.set(-1, y, z, "W")
    for x in (-5, -4, 4, 5):
        b.set(x, 6, 1, "Q")
    # ---- lamps
    b.lamps(3, [(-4, -4), (0, -4), (4, -4), (-4, 0), (4, 0), (0, -1), (-4, 4), (2, 3), (-1, -7), (1, -7), (-3, 5), (5, 4)])
    b.lamps(8, [(-4, -4), (0, -4), (4, -4), (-4, 0), (4, 0), (0, -1), (-4, 4), (3, 3), (5, 4)])
    return b


SOUNDNESS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "test", "java", "com", "jrpetty", "mcassistant",
                         "village", "BlueprintSoundnessTest.java")


def footprints(built):
    """The drawings' footprints and door sides, as BlueprintSoundnessTest.FOOTPRINTS has them (between its premises
    markers): "name groundW groundD fullW fullD front"."""
    with open(SOUNDNESS, encoding="utf-8") as f:
        src = f.read()
    a = src.index("// premises-begin")
    a = src.index("\n", a) + 1
    e = src.index("        // premises-end")
    have = {}
    for line in src[a:e].splitlines():
        line = line.strip()
        if line.startswith('"'):
            have[line[1:line.index(" ")]] = line
    for b in built:
        gw, gd, fw, fd = b.extent()
        have[b.name] = '"%s %d %d %d %d %s",' % (b.name, gw, gd, fw, fd, b.door_side())
    body = "".join("        %s\n" % have[k] for k in sorted(have))
    with open(SOUNDNESS, "w", encoding="utf-8") as f:
        f.write(src[:a] + body + src[e:])


def main(names):
    built = []
    for name in names or sorted(DESIGNS):
        b = DESIGNS[name]()
        b.write()
        built.append(b)
        w, d, h = b.size()
        print("%-18s %2d x %2d x %2d  %s" % (name, w, d, h, {k: v for k, v in b.count().items() if v}))
    footprints(built)


if __name__ == "__main__":
    main(sys.argv[1:])
