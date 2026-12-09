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

from premises_kit import Building, auto_lamps, check_tags, dark_cells, guard_holes, put_rails, stair, sym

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


@design
def shop_grand():
    """The department store: three floors of departments round a glass-roofed atrium and its grand stair."""
    b = Building("shop_grand", 12, 11)
    b.header = [
        "The grand shop: the department store, three floors of departments round a well of light under a glass lantern.",
        "A front of dressed stone and plate glass (six display windows three blocks high over stone stall-risers, the",
        "double doors under a fanlight, lamp posts at the steps, a canopy the length of the shop front), two storeys of",
        "brick over it with stone quoins and string courses, a stone cornice, a balustrade round a",
        "deck of stone, a pavilion with a pyramid roof at each corner and a tower over the door. Inside, the grand",
        "stair rises up the middle of the atrium to the first floor and a second flight beside it to the second, a railed",
        "gallery round the well on each floor. Ground floor: the provisions and household counters (casks, each with",
        "room in front for its price tag), shelves of casks and chests behind them; the stockroom across the back (a",
        "wall of chests, casks, the hands' bench, the delivery door to the yard). First floor: the drapery and the",
        "ironmongery, more counters and shelves, rugs on the boards. Second floor: books and furnishings (walls of",
        "shelves), the tea room (four tables with cloths, eight chairs, its own stove and bench) and the manager's",
        "office with the stock book and the takings chest.",
        "Footprint: 25 wide x 21 deep (walls 23 x 19, the steps, lamp posts, canopy and cornice round them); three",
        "storeys, the tower and its roof, 28 layers.",
        "Needs: dressed stone and brick in quantity, glass (the shop front, the windows, the lantern over the atrium),",
        "planks and logs for the floors and the roof.",
    ]
    # ---- the footing, the steps, the lamp posts, the canopy over the shop front
    b.footing(-11, 11, -9, 9)
    for x in range(-2, 3):
        b.set(x, -1, -10, "k")
    for x in (-3, 3):
        b.set(x, 0, -10, "P")
        b.set(x, 1, -10, "l")
    for x in range(-10, 11):
        b.set(x, 4, -10, "=")
    # ---- the ground storey: stone piers and plate glass three blocks high
    G = {"S": "SSSS", "w": "SGGG", "d": "D.GS", "p": "SSGS", "g": "SGGS", "8": "8.SS"}
    b.run_x(-9, -11, 0, "SwwwSwwwSSdpdSSwwwSwwwS", G)
    b.run_x(9, -11, 0, "SggSSggSSSS8SSSSggSSggS", G)
    b.run_z(-11, -8, 0, "wwwSggSSggSSggSSS", G)                   # z -8..8
    b.run_z(11, -8, 0, "wwwSggSSggSSggSSS", G)
    # ---- the floors on their stone string courses, each with its well
    well4 = {(x, z) for x in range(-2, 3) for z in range(-3, 1)} | {(-2, 1), (2, 1)}
    well9 = {(x, z) for x in range(-2, 3) for z in range(-3, 2)} | {(-3, 0), (-3, -1), (-3, -2)}
    shaft = {(x, z) for x in range(-2, 3) for z in range(-3, 2)}
    for y, holes in ((4, well4), (9, well9), (14, shaft)):
        b.floor(y, -11, 11, -9, 9, corner="S", along_x="S", along_z="S", holes=holes)
    # ---- the upper storeys: brick, stone quoins, sills and lintels
    U = {"Q": "SSSS", "Z": "ZZZZ", "g": "ZGGZ"}
    for y0 in (5, 10):
        b.run_x(-9, -11, y0, "QZggZggZZZgggZZZggZggZQ", U)
        b.run_x(9, -11, y0, "QZggZggZZZZgZZZZggZggZQ", U)
        b.run_z(-11, -8, y0, "ZggZggZZggZZggZZZ", U)
        b.run_z(11, -8, y0, "ZggZggZZggZZggZZZ", U)
    # ---- the cornice: an upturned stair all round under the roof's edge
    for x in range(-11, 12):
        b.set(x, 14, -10, "n")
        b.set(x, 14, 10, "u")
    for z in range(-9, 10):
        b.set(-12, 14, z, "}")
        b.set(12, 14, z, "{")
    # ---- the roof: a deck of stone slabs behind a balustrade, the glass lantern over the well, a pavilion at each
    #      corner and the tower over the door, each under a pyramid roof
    for x in range(-11, 12):
        for z in range(-9, 10):
            if x in (-11, 11) or z in (-9, 9):
                post = (x + z) % 3 == 0 or (x in (-11, 11) and z in (-9, 9))
                b.set(x, 15, z, "S" if post else "P")
                if post:
                    b.set(x, 16, z, "s")
            elif not (-3 <= x <= 3 and -4 <= z <= 2):
                b.set(x, 15, z, "s")
    for x in range(-3, 4):
        for z in range(-4, 3):
            ring = x in (-3, 3) or z in (-4, 2)
            b.set(x, 15, z, "O" if ring else ".")
            b.set(x, 16, z, "O" if ring else ".")
            b.set(x, 17, z, "O")
    T = {"S": "SSS", "g": "SGS", "G": "GGS"}
    for (x0, z0) in ((-11, -9), (9, -9), (-11, 7), (9, 7)):            # the corner pavilions
        b.run_x(z0, x0, 15, "SgS", T)
        b.run_x(z0 + 2, x0, 15, "SgS", T)
        b.run_z(x0, z0 + 1, 15, "g", T)
        b.run_z(x0 + 2, z0 + 1, 15, "g", T)
        b.floor(18, x0, x0 + 2, z0, z0 + 2, corner="S", along_x="S", along_z="S", inner="S")
    TT = {"S": "SSSSSSS", "g": "SGGSGGS", "o": "SGGSGGS", "w": "SSSSGGS"}
    b.run_x(-9, -3, 15, "SgSoSgS", TT)                             # the tower over the door, two tiers of windows
    b.run_x(-5, -3, 15, "SSSSSSS", TT)
    b.run_z(-3, -8, 15, "wgw", TT)
    b.run_z(3, -8, 15, "wgw", TT)
    b.floor(22, -3, 3, -9, -5, corner="S", along_x="S", along_z="S", inner="f")
    b.roof([("hip", -11, -9, -9, -7, 18, 1), ("hip", 9, 11, -9, -7, 18, 1),
            ("hip", -11, -9, 7, 9, 18, 1), ("hip", 9, 11, 7, 9, 18, 1),
            ("hip", -3, 3, -9, -5, 22, 1)], wall="S")
    # ---- the ground floor: counters, shelves, the stockroom, the grand stair
    b.plan(0, "\n".join([
        sym("?CCCCCCCCC.", "."),                                   # z 8: the stockroom's wall of chests
        sym("?..........", "."),
        sym("?.QQQQQQ...", "."),                                   # z 6: casks two high
        sym("?..........", "."),
        sym("?WWWWDWWW..", "."),                                   # z 4: the partition
        sym("?QCQ..QCQ..", "."),                                   # z 3: shelves
        sym("?..........", "."),
        sym("?.QQQQQ....", "."),                                   # z 1: the back counters
        sym("?..........", "."),
        sym("?..........", "."),
        sym("?..........", "."),
        sym("?..........", "."),
        sym("?Q.Q.......", "."),                                   # z -4: the side counters, staff, shelves
        sym("?).Q.......", "."),
        sym("?Q.Q.......", "."),
        sym("?).Q.......", "."),
        sym("?..Q..Q....", "."),                                   # z -8: lit casks in the windows
    ]), x0=-11, z1=8)
    for x in list(range(-9, -3)) + list(range(4, 10)):
        b.set(x, 1, 6, "Q")
    for x in (-10, 10):
        for z in (-4, -6):
            b.set(x, 1, z, "Q")
    for x in (-8, -5, 5, 8):
        b.set(x, 1, -8, "l")
    b.set(0, 0, 3, "T")                                           # the hands' bench behind the stair
    b.set(1, 0, 3, "Q")
    for y in (1, 2, 3):
        for x in list(range(-10, -2)) + list(range(3, 11)):
            if not (abs(x) == 6 and y == 1):
                b.set(x, y, 4, "W")
    for x in (-1, 0, 1):
        stair(b, x, -3, 0, "B", 5, rail=False)
    # ---- the first floor: the drapery and the ironmongery
    b.plan(5, "\n".join([
        sym("?CQQCQQC...", "."),
        sym("?..........", "."),
        sym("?.QQQQQ....", "."),
        sym("?..........", "."),
        sym("?..........", "."),
        sym("?..........", "."),
        sym("?..........", "."),
        sym("?..........", "."),
        sym("?..........", "."),
        sym("?.XXXXX....", "."),
        sym("?.XXXXX....", "."),
        sym("?..........", "."),
        sym("?Q.Q.......", "."),
        sym("?).Q.......", "."),
        sym("?Q.Q.......", "."),
        sym("?).Q.......", "."),
        sym("?..........", "."),
    ]), x0=-11, z1=8)
    for x in (-10, 10):
        for z in (-4, -6):
            b.set(x, 6, z, "Q")
    stair(b, -3, 1, 5, "F", 5, rail=False)
    # ---- the second floor: the office, the tea room, books and furnishings
    b.plan(10, "\n".join([
        "?KKKKK)....W.<P>.<P>.M?",
        "?.......r..W..........?",
        "?..........W.<P>.<P>.T?",
        "?WWWWDWWWWWW.........Q?",
        "?.....................?",
        "?.QQQQ................?",
        "?.....................?",
        "?.....................?",
        "?.....................?",
        "?.....................?",
        "?.XXXX................?",
        "?K....................?",
        "?K.Q...............Q.Q?",
        "?K.Q...............Q.(?",
        "?K.Q...............Q.Q?",
        "?K.Q...............Q.(?",
        "?K....................?",
    ]), x0=-11, z1=8)
    for (x, y, z), c in list(b.g.items()):
        if c == "P" and y == 10:
            b.set(x, 11, z, "X")
    for z in (-4, -6):
        b.set(10, 11, z, "Q")
    for y in (11, 12, 13):
        for x in range(-10, 1):
            if not (x == -6 and y == 11):
                b.set(x, y, 5, "W")
        for z in range(6, 9):
            b.set(0, y, z, "W")
    guard_holes(b, keep={(x, 5, 2) for x in (-1, 0, 1)} | {(-3, 10, -4)})
    auto_lamps(b)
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
