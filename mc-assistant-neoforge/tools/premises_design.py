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
        "Footprint: 21 wide x 20 deep on the ground (walls 21 x 19, the steps and lamp posts), 23 x 21 with the",
        "canopy and cornice; three storeys, the tower and its roof, 27 layers.",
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
    b.squeeze(drop_x=(-5, 5))                                      # twenty-one across on the ground
    guard_holes(b, keep={(x, 5, 2) for x in (-1, 0, 1)} | {(-3, 10, -4)})
    auto_lamps(b)
    return b

# ============================================================================ the restaurant

@design
def restaurant_large():
    """A stone dining room with a timber storey over it, a terrace of tables under a balcony of more tables."""
    b = Building("restaurant_large", 8, 8)
    b.header = [
        "The large restaurant: a dining room of dressed stone with a timber storey over it under a hipped roof with two",
        "dormers, a terrace",
        "of tables out front under a balcony with more tables on it, and the kitchen across the back with its hearth and",
        "chimney. Ground floor: nine tables with cloths in three rows, a chair either side of each; the pass (three",
        "casks in a hatch through the kitchen wall); the kitchen behind (two smokers and two ovens along the back wall",
        "with the hearth in it, the cold bench, the brewing stand for the tea, the sink, the clean plates' chest, the",
        "larder casks) and its back door to the yard. The stair up the left wall to the first-floor dining room: six",
        "more tables, a service counter, the door out onto the balcony and its two tables, and the private dining room",
        "at the back with its long table for fourteen. The terrace: four tables under the balcony, lanterns under it.",
        "Footprint: 17 wide x 17 deep (walls 15 x 12, the terrace and balcony four deep in front, eaves round); two",
        "storeys and the roof, 18 layers.",
        "Needs: dressed stone (the ground storey, the terrace paving), brick (the chimney), logs and planks, glass.",
    ]
    b.footing(-7, 7, -4, 7)
    for x in range(-7, 8):                                        # the terrace's paving
        for z in range(-8, -4):
            b.set(x, -1, z, "S")
    G = {"S": "SSSS", "g": "SGGS", "d": "D.SS", "h": "hSSS", "8": "8.SS"}
    b.run_x(-4, -7, 0, "SgggSgSdSgSgggS", G)
    b.run_x(7, -7, 0, "SSgSSSShSSS8gSS", G)
    b.run_z(-7, -3, 0, "ggSggSSSgS", G)                           # z -3..6
    b.run_z(7, -3, 0, "ggSggSSSgS", G)
    for x in (-7, -3, 3, 7):                                      # the balcony's posts
        for y in range(0, 4):
            b.set(x, y, -8, "L")
    T = {"L": "LLLL", "g": "WGGW", "D": "D.WW", "W": "WWWW"}
    b.run_x(-4, -7, 5, "LggLggLDLggLggL", T)
    b.run_x(7, -7, 5, "LggLggLWLggLggL", T)
    b.run_z(-7, -3, 5, "ggLggLggLg", T)
    b.run_z(7, -3, 5, "ggLggLggLg", T)
    b.floor(9, -7, 7, -4, 7)
    b.roof([("hip", -7, 7, -4, 7, 9, 1), ("z", -5, -3, -4, -2, 10, 1, 9), ("z", 3, 5, -4, -2, 10, 1, 9)],
           windows={(-4, 10, -4), (-4, 11, -4), (4, 10, -4), (4, 11, -4)})
    b.chimney(0, 1, 4, 5, 9, 16)                                  # the kitchen chimney, up through the roof
    # the balcony's rail and its lamps
    for x in range(-7, 8):
        b.set(x, 5, -8, "P")
    for z in range(-7, -4):
        b.set(-7, 5, z, "P")
        b.set(7, 5, z, "P")
    for x in (-7, 0, 7):
        b.set(x, 6, -8, "l")
    # ---- the ground floor: the kitchen, the pass, the dining room, the terrace
    b.plan(0, """
        ?QMMUU...TI.&C?
        ?.............?
        ?Q...........Q?
        ?WDWWWQQQWWWWW?
        ?..<P>.<P>.<P>?
        ?.............?
        ?..<P>.<P>.<P>?
        ?.............?
        ?..<P>.<P>.<P>?
        ?.............?
    """, x0=-7, z1=6)
    b.plan(0, """
        .<P><P>.<P><P>.
    """, x0=-7, z1=-6)
    holes = stair(b, -6, -3, 0, "B", 5, rail=False)
    b.floor(4, -7, 7, -8, 7, holes=set(holes))
    for y in (1, 2, 3):                                           # the kitchen wall, the hatch over the pass
        for x in range(-6, 7):
            if (x == -5 and y == 1) or (abs(x) <= 1 and y == 1):
                continue
            b.set(x, y, 3, "W")
    # ---- upstairs: the dining room, the balcony, the private room
    b.plan(5, """
        ?..^^^^^^^....?
        ?..PPPPPPP....?
        ?..vvvvvvv....?
        ?WDWWWWWWWWWWW?
        ?...QQ........?
        ?..<P>.<P>.<P>?
        ?.............?
        ?..<P>.<P>.<P>?
        ?.............?
    """, x0=-7, z1=6)
    for y in (6, 7, 8):
        for x in range(-6, 7):
            if not (x == -5 and y == 6):
                b.set(x, y, 3, "W")
    b.plan(5, """
        ..<P>.....<P>..
    """, x0=-7, z1=-6)
    for (x, y, z), c in list(b.g.items()):
        if c == "P" and y in (0, 5) and b.get(x, y + 1, z) == "." and not (y == 5 and (z == -8 or abs(x) == 7)):
            b.set(x, y + 1, z, "X")
    b.lamps(3, [(-1, -5), (1, -5), (-5, -6), (5, -6), (4, 6)])
    guard_holes(b, keep={(-6, 5, 2)})
    auto_lamps(b)
    return b


@design
def restaurant_grand():
    """The grand restaurant: a brasserie and bar below, a grand dining room and two private rooms above, a terrace."""
    b = Building("restaurant_grand", 12, 11)
    b.header = [
        "The grand restaurant: a brasserie of dressed stone and plate glass with a brick storey over it, a deep canopy",
        "along the front with a cloth over it and a balcony in the middle, a hipped roof with a gable over the door and",
        "the kitchen chimney, and a paved terrace of tables in front behind a rail and flower beds, lamp posts at its",
        "corners. Ground floor: the brasserie (fourteen tables with cloths, a chair either side), the bar (five casks",
        "across, each with room for its tag, the casks two high behind it), the pass through the kitchen wall between",
        "two swing doors, and the kitchen across the back: three smokers, three ovens, the hearth in the back wall and a",
        "grill in the middle, two brewing stands, two sinks, the cold benches, the plate chests and the larder, its back",
        "door to the yard. A broad stair up the right wall to the grand dining room (fourteen tables more, a servery, the",
        "balcony over the door) and the two private dining rooms at the back, each with its long table for fourteen.",
        "The terrace: eight tables more.",
        "Footprint: 21 wide x 20 deep on the ground (walls 21 x 16, the terrace four deep in front), 23 x 21 with the",
        "eaves; two storeys and the roof, 21 layers.",
        "Needs: dressed stone (the ground storey, the terrace), brick (the upper storey, the chimney), glass in quantity,",
        "logs and planks, wool (the canopy's cloth, the tablecloths).",
    ]
    b.footing(-11, 11, -6, 9)
    for x in range(-11, 12):                                      # the terrace
        for z in range(-11, -6):
            b.set(x, -1, z, "S")
    G = {"S": "SSSS", "g": "SGGG", "D": "D.GG", "h": "hSSS", "8": "8.SS", "w": "SGGS"}
    b.run_x(-6, -11, 0, "SgggSgggSgDSDgSgggSgggS", G)
    b.run_x(9, -11, 0, "SwwSwwSSSSShSSS8SwwSwwS", G)
    b.run_z(-11, -5, 0, "wwSwwSSSSwwSSS", G)                      # z -5..8
    b.run_z(11, -5, 0, "wwSwwSSSSwwSSS", G)
    # ---- the ground floor
    b.plan(0, "\n".join([
        "?CMMM.UUU..h.II.&&CCQQ?",                                  # z 8 (the hearth is in the wall behind)
        "?.....................?",
        "?........TT.TT........?",
        "?.....................?",
        "?WWWWWWWDWQQQWDWWWWWWW?",                                  # z 4: the kitchen wall, the pass, the swing doors
        "?..QQQQQ..............?",                                  # z 3: casks behind the bar
        "?.....................?",
        "?..QQQQQ..............?",                                  # z 1: the bar
        "?.....................?",
        "?.<P>.<P>.......<P>...?",
        "?.....................?",
        "?.<P>.<P>.....<P>.<P>.?",
        "?.....................?",
        "?.<P>.<P>.....<P>.<P>.?",
    ]), x0=-11, z1=8)
    b.set(0, 0, 8, ".")
    b.set(0, 0, 6, "h")                                           # the grill
    for x in range(-8, -3):
        b.set(x, 1, 3, "Q")
    for y in (1, 2, 3):
        for x in range(-10, 11):
            if (abs(x) == 3 and y == 1) or (abs(x) <= 1 and y == 1):
                continue
            b.set(x, y, 4, "W")
    for x in (9, 10):
        holes = stair(b, x, -1, 0, "B", 5, rail=False)
    holes = {(x, z) for x in (9, 10) for z in (0, 1, 2)}
    # ---- the terrace: its rail and beds, its tables and lamp posts
    for x in range(-11, 12):
        if abs(x) > 1:
            b.set(x, 0, -11, "P")
    for z in range(-10, -6):
        b.set(-11, 0, z, "P")
        b.set(11, 0, z, "P")
    for x in (-11, 11):
        b.set(x, 1, -11, "l")
    for x in (-2, 2):
        b.set(x, 0, -11, "P")
        b.set(x, 1, -11, "l")
    for x in (-9, -5, 5, 9):
        for z in (-9, -7):
            b.set(x - 1, 0, z, "<")
            b.set(x, 0, z, "P")
            b.set(x + 1, 0, z, ">")
    for x in (-7, 7):
        b.set(x, -1, -10, "d")
        b.set(x, 0, -10, "*")
    # ---- the canopy over the front (a cloth over it), the balcony in the middle
    b.floor(4, -11, 11, -6, 9, corner="S", along_x="S", along_z="S", holes=holes)
    for x in range(-11, 12):
        for z in (-7, -8):
            if abs(x) <= 3:
                continue
            b.set(x, 4, z, "=")
            b.set(x, 5, z, "X")
    b.floor(4, -3, 3, -8, -7, corner="S", along_x="S", along_z="S", inner="f")
    for x in range(-3, 4):
        b.set(x, 5, -8, "P")
    for z in (-7,):
        b.set(-3, 5, z, "P")
        b.set(3, 5, z, "P")
    b.set(-3, 6, -8, "l")
    b.set(3, 6, -8, "l")
    # ---- the upper storey: brick, stone quoins, tall windows
    U = {"Q": "SSSS", "Z": "ZZZZ", "g": "ZGGS", "D": "D.GS"}
    b.run_x(-6, -11, 5, "QZggZggZZgZDZgZZggZggZQ", U)
    b.run_x(9, -11, 5, "QZggZggZZggZggZZggZggZQ", U)
    b.run_z(-11, -5, 5, "ggZggZggZggZgZ", U)
    b.run_z(11, -5, 5, "ggZggZggZggZgZ", U)
    b.floor(9, -11, 11, -6, 9, corner="S", along_x="S", along_z="S")
    # ---- upstairs: the grand dining room, the servery, the private rooms
    b.plan(5, "\n".join([
        "?.^^^^^^^...^^^^^^^...?",
        "?.PPPPPPP...PPPPPPP...?",
        "?.vvvvvvv...vvvvvvv...?",
        "?WWWWWWWWWDWWWWWWWWWDW?",
        "?.....................?",
        "?.<P>.<P>.<P>..QQ.....?",
        "?.....................?",
        "?.<P>.<P>.<P>.<P>.....?",
        "?.....................?",
        "?.<P>.<P>.<P>.<P>.<P>.?",
        "?.....................?",
        "?.<P>.<P>.<P>.<P>.<P>.?",
        "?.....................?",
        "?.....................?",
    ]), x0=-11, z1=8)
    for y in (6, 7, 8):
        for x in range(-10, 11):
            if not (x in (-1, 9) and y == 6):
                b.set(x, y, 5, "W")
        for z in (6, 7, 8):
            b.set(0, y, z, "W")
    for (x, y, z), c in list(b.g.items()):
        if c == "P" and y in (0, 5) and b.get(x, y + 1, z) == "." and b.get(x, y - 1, z) != "." and not (y == 0 and z == -11) \
                and not (y == 5 and (z == -8 or (abs(x) == 3 and z == -7))) and not (y == 0 and abs(x) == 11):
            b.set(x, y + 1, z, "X")
    b.lamps(3, [(-2, -8), (2, -8), (0, -7)])
    # ---- brought in to twenty-one each way on the ground: a bay out of each side, the terrace's planting row
    b.squeeze(drop_x=(-6, 6), drop_z=(-10,))
    for z in (-9, -7):
        b.set(-6, 0, z, "<")
        b.set(6, 0, z, ">")
    for x, c in ((4, "<"), (5, "P"), (6, ">")):
        b.set(x, 0, -1, c)
    b.set(5, 1, -1, "X")
    b.roof([("hip", -10, 10, -6, 9, 9, 1), ("z", -3, 3, -6, 1, 9, 1)], wall="Z",
           windows={(0, 11, -6), (0, 12, -6), (-1, 11, -6), (1, 11, -6)})
    b.chimney(-1, 0, 5, 6, 9, 19)                                 # the kitchen chimney, up through the roof
    guard_holes(b, keep={(8, 5, 4), (9, 5, 4)})
    auto_lamps(b)
    return b


# ============================================================================ the café

@design
def cafe_large():
    """A café with a glasshouse on the street: tables under glass in front, the counter and kitchen behind, a tea room
    upstairs."""
    b = Building("cafe_large", 8, 8)
    b.header = [
        "The large café: a two-storey café with a glasshouse out on the street. The glasshouse: a dwarf wall of dressed",
        "stone, glass on timber posts and a glass roof, six tables with cloths inside it and lamps hung from the roof.",
        "Behind it the café proper, brick below and timber above under a gabled roof with a chimney: the counter of",
        "casks across the room (room in front of each for its tag), behind it two smokers, the bench and two brewing",
        "stands for the tea and the coffee; through the wall the kitchen (two ovens, a smoker, the bench, the sink, the",
        "chests, the larder casks) and the back door. A stair up the right wall to the tea room: ten tables, a",
        "service counter for the cakes, windows over the glasshouse.",
        "Footprint: 17 wide x 17 deep (the café 15 x 10, the glasshouse 15 x 6 in front, eaves round); two storeys and",
        "the roof, 17 layers.",
        "Needs: glass in quantity (the glasshouse), brick, dressed stone, logs and planks.",
    ]
    b.footing(-7, 7, -8, 7)
    # ---- the glasshouse: glass on posts over a dwarf wall, a glass roof on a frame
    H = {"L": "LLLL", "g": "SGGG", "d": "D.GG"}
    b.run_x(-8, -7, 0, "LgggLggdggLgggL", H)
    b.run_z(-7, -7, 0, "ggggg", H)                                # z -7..-3
    b.run_z(7, -7, 0, "ggggg", H)
    for x in range(-7, 8):
        for z in range(-8, -2):
            if x in (-7, 7) and z == -8:
                c = "L"
            elif z == -8:
                c = "-"
            elif x in (-7, 7):
                c = "|"
            else:
                c = "O"
            b.set(x, 4, z, c)
    # ---- the café: brick below
    G = {"Z": "ZZZZ", "g": "ZGGZ", "a": "..ZZ", "8": "8.ZZ", "q": "SSSS"}
    b.run_x(-2, -7, 0, "qZggZZaaaZZggZq", G)                      # its front, open onto the glasshouse
    b.run_x(7, -7, 0, "qZgZZZZZZZ8ZgZq", G)
    b.run_z(-7, -1, 0, "gZZgZggZ", G)                             # z -1..6
    b.run_z(7, -1, 0, "ZZZZZggZ", G)
    b.plan(0, """
        ?QQUU.M.T&.CC.?
        ?.............?
        ?Q............?
        ?WWWWWDWWWWWW.?
        ?QMTI.....IC..?
        ?.............?
        ?.QQQQ...QQQQ.?
        ?.............?
    """, x0=-7, z1=6)
    b.set(5, 0, 2, "M")
    b.set(-6, 1, 4, "Q")                                          # the larder casks two high
    for y in (1, 2, 3):
        for x in range(-6, 6):
            if not (x == -1 and y == 1):
                b.set(x, y, 3, "W")
    holes = stair(b, 6, -1, 0, "B", 5, rail=False)
    b.floor(4, -7, 7, -2, 7, holes=set(holes))
    # ---- timber above, a gabled roof, the chimney over the kitchen
    T = {"L": "LLLL", "g": "WGGW", "W": "WWWW"}
    b.run_x(-2, -7, 5, "LggLgLgggLgLggL", T)
    b.run_x(7, -7, 5, "LggLWWLWLWWLggL", T)
    b.run_z(-7, -1, 5, "ggLggLgg", T)
    b.run_z(7, -1, 5, "ggLggLgg", T)
    b.floor(9, -7, 7, -2, 7)
    b.roof([("x", -7, 7, -2, 7, 9, 1)], windows={(-7, 11, 2), (-7, 11, 3), (7, 11, 2), (7, 11, 3)})
    b.chimney(-4, -3, 5, 5, 9, 15)
    # ---- the glasshouse's tables, the tea room upstairs
    b.plan(0, """
        ..<P>.....<P>..
        ...............
        ..<P>.....<P>..
        ...............
        ..<P>.....<P>..
    """, x0=-7, z1=-3)
    b.plan(5, """
        ?.<P>.<P>.....?
        ?.............?
        ?.<P>.<P>.<P>.?
        ?.............?
        ?.<P>.<P>.<P>.?
        ?.............?
        ?.<P>.<P>.QQ..?
        ?.............?
    """, x0=-7, z1=6)
    for (x, y, z), c in list(b.g.items()):
        if c == "P" and y in (0, 5) and b.get(x, y + 1, z) == ".":
            b.set(x, y + 1, z, "X")
    guard_holes(b, keep={(6, 5, 4)})
    auto_lamps(b)
    return b


@design
def cafe_grand():
    """The grand tea rooms: a winter garden of glass between two terraces, the patisserie and the coffee bar, a big
    kitchen, the tea rooms upstairs and a gallery over the winter garden."""
    b = Building("cafe_grand", 12, 11)
    b.header = [
        "The grand café: the tea rooms. A winter garden of glass two storeys high in the middle of the front (glass on",
        "timber posts over a stone dwarf wall, a glass gable roof, lamp posts among its tables, a gallery across its",
        "back at the first floor), a terrace of tables either side of it under a cloth canopy, and behind them the tea",
        "rooms themselves: stone below and brick above under a hipped roof with two chimneys. Ground floor: the",
        "patisserie counter (sixteen casks the width of the room, each with room for its tag), the coffee bar behind it",
        "(smokers, brewing stands, benches, chests), tables before it, and through the wall the kitchen: four ovens,",
        "three smokers, two brewing stands, the benches, two sinks, the plate chests, the larder and the back door. A",
        "stair up either side wall to the first floor: the tea rooms (twenty tables), two service counters, and the",
        "doors out onto the gallery over the winter garden.",
        "Footprint: 21 wide x 20 deep on the ground (the tea rooms 21 x 13, the winter garden and terraces seven deep",
        "in front), 23 x 21 with the eaves; two storeys and the roof, 19 layers.",
        "Needs: glass in quantity (the winter garden), dressed stone and brick, logs and planks, wool (the canopy).",
    ]
    b.footing(-11, 11, -10, 9)
    # ---- the winter garden (x -5..5, z -10..-4): glass on posts, two storeys high, a glass gable roof
    W = {"L": "LLLLLLLLL", "g": "SGGGGGGGG", "d": "D.GGGGGGG"}
    b.run_x(-10, -5, 0, "LggLgdgLggL", W)
    b.run_z(-5, -9, 0, "gggLgg", W)                               # z -9..-4
    b.run_z(5, -9, 0, "gggLgg", W)
    for z in range(-10, -3):
        for x in range(-5, 6):
            top = 9 + 5 - abs(x)
            b.set(x, top, z, "O")
            if z == -10:
                for y in range(9, top):
                    b.set(x, y, z, "O")
    # the gallery across its back at the first floor, on a beam
    for x in range(-4, 5):
        for z in range(-6, -3):
            b.set(x, 4, z, "-" if z == -6 else "f")
    # ---- the terraces either side, under a cloth canopy
    for x in list(range(-11, -5)) + list(range(6, 12)):
        for z in range(-10, -3):
            b.set(x, -1, z, "S")
        for z in (-4, -5):
            b.set(x, 4, z, "=")
            b.set(x, 5, z, "X")
    for z in range(-10, -3):
        b.set(-11, 0, z, "P")
        b.set(11, 0, z, "P")
    for x in list(range(-10, -6)) + list(range(7, 11)):
        b.set(x, 0, -10, "P")
    for x, z in ((-11, -10), (11, -10)):
        b.set(x, 1, z, "l")
    for x in (-8, 8):
        for z in (-8, -6):
            b.set(x - 1, 0, z, "<")
            b.set(x, 0, z, "P")
            b.set(x + 1, 0, z, ">")
    # ---- the tea rooms (x -11..11, z -3..9): stone below
    G = {"S": "SSSS", "g": "SGGG", "w": "SGGS", "o": "..SS", "8": "8.SS", "D": "D.SS"}
    b.run_x(-3, -11, 0, "SgDgggSwSoooooSwSgggDgS", G)
    b.run_x(9, -11, 0, "SwwSwwSSSSS8SSSSSwwSwwS", G)
    b.run_z(-11, -2, 0, "wwSwwSSwwSS", G)                         # z -2..8
    b.run_z(11, -2, 0, "wwSwwSSwwSS", G)
    b.plan(0, "\n".join([
        "?CMMM.UUUU...II.&&CCQQ?",                                  # z 8: the kitchen's stations
        "?.....................?",
        "?.......TTT.TTT.......?",
        "?WWWWDWWWWWWWWWWWDWWWW?",                                  # z 5: the kitchen wall
        sym("?QMTI.ICC..", "."),                                    # z 4: the coffee bar
        "?.....................?",
        "?.QQQQQQQQ...QQQQQQQQ.?",                                  # z 2: the patisserie counter
        "?.....................?",
        sym("?..<P>.<P>.", "."),
        "?.....................?",
        sym("?..<P>.<P>.", "."),
    ]), x0=-11, z1=8)
    for y in (1, 2, 3):
        for x in range(-10, 11):
            if not (abs(x) == 6 and y == 1):
                b.set(x, y, 5, "W")
    holes = set()
    for x in (-10, 10):
        holes |= set(stair(b, x, -2, 0, "B", 5, rail=False))
    for x, z in ((-3, -7), (3, -7), (-3, -9), (3, -9)):           # the winter garden's tables and lamp posts
        b.set(x - 1, 0, z, "<")
        b.set(x, 0, z, "P")
        b.set(x + 1, 0, z, ">")
    for x, z in ((0, -7), (-4, -5), (4, -5), (-1, -9), (1, -9)):
        b.set(x, 0, z, "P")
        b.set(x, 1, z, "l")
    b.floor(4, -11, 11, -3, 9, corner="S", along_x="S", along_z="S", holes=holes)
    # ---- brick above, a hipped roof, the chimneys over the kitchen
    U = {"Q": "SSSS", "Z": "ZZZZ", "g": "ZGGS", "D": "D.ZS"}
    b.run_x(-3, -11, 5, "QZggZggZDZZZZZDZggZggZQ", U)
    b.run_x(9, -11, 5, "QZggZggZZggZggZZggZggZQ", U)
    b.run_z(-11, -2, 5, "ggZggZggZgg", U)
    b.run_z(11, -2, 5, "ggZggZggZgg", U)
    b.floor(9, -11, 11, -3, 9, corner="S", along_x="S", along_z="S")
    # ---- the tea rooms upstairs
    b.plan(5, "\n".join([
        "?.<P>.<P>.<P>.<P>.<P>.?",
        "?.....................?",
        "?.<P>.<P>.<P>.<P>.<P>.?",
        "?.....................?",
        "?.....................?",
        sym("?..<P>.<P>Q", "Q"),
        "?.....................?",
        sym("?..<P>.<P>.", "."),
        "?.....................?",
        sym("?..<P>.<P>.", "."),
        "?.....................?",
    ]), x0=-11, z1=8)
    for (x, y, z), c in list(b.g.items()):
        if c == "P" and y in (0, 5) and b.get(x, y + 1, z) == "." and b.get(x, y - 1, z) not in ".":
            if y == 0 and (z == -10 or abs(x) == 11):
                continue
            b.set(x, y + 1, z, "X")
    # ---- brought in to twenty-one across on the ground: a bay out of each terrace and tea room
    b.squeeze(drop_x=(-8, 8))
    for y, zs in ((0, (-8, -6)), (5, (8, 6))):
        for z in zs:
            for x0 in (-9, 7):
                b.set(x0, y, z, "<"); b.set(x0 + 1, y, z, "P"); b.set(x0 + 2, y, z, ">")
                b.set(x0 + 1, y + 1, z, "X")
    b.roof([("hip", -10, 10, -3, 9, 9, 1)], open_cells={(x, -4) for x in range(-5, 6)})
    b.chimney(-6, -5, 7, 7, 9, 17)
    b.chimney(5, 6, 7, 7, 9, 17)
    guard_holes(b, keep={(-9, 5, 3), (9, 5, 3)})
    auto_lamps(b)
    return b


# ============================================================================ the tavern

@design
def tavern_large():
    """A country pub: a long taproom of rough stone with its bar and inglenook, rooms for travellers upstairs, a fenced
    beer garden behind."""
    b = Building("tavern_large", 8, 8)
    b.header = [
        "The large tavern: a long low pub of rough stone with a timber storey over it under a steep roof with two",
        "dormers, a gabled porch on posts over the door with a lamp under it, a stone chimney up the left end from the",
        "inglenook, and a beer garden behind it behind a fence with",
        "a gate. Ground floor: the taproom, its bar of seven casks across the back (room for each one's tag), the",
        "barman's casks two high behind it with a smoker and an oven for the pies and stews, the inglenook fire in the",
        "end wall with tables round it, more tables down",
        "the room, the music corner (its note blocks) and the back door out to the garden. The stair up the right wall",
        "to the club room (tables, its own counter) and two rooms for travellers, a bed, a chest and a lamp in each.",
        "The garden: four tables with their chairs, lanterns on the fence posts.",
        "Footprint: 17 wide x 17 deep (walls 15 x 9, the chimney at the end, the garden behind); two storeys and the",
        "roof, 17 layers.",
        "Needs: rough stone (the ground storey), dressed stone (the chimney), logs and planks, glass.",
    ]
    b.footing(-7, 7, -4, 4)
    b.set(0, -1, -5, "k")
    # the porch over the door: two posts, a little gable, a lamp under its beam
    for x in (-2, 2):
        for y in (0, 1, 2):
            b.set(x, y, -6, "L")
    for z in (-6, -5):
        b.set(-2, 3, z, ">")
        b.set(2, 3, z, "<")
        b.set(-1, 4, z, ">")
        b.set(1, 4, z, "<")
        b.set(0, 5, z, "_")
    for x in (-1, 0, 1):
        b.set(x, 3, -6, "-")
    b.set(0, 4, -6, "W")
    b.set(0, 4, -5, "W")
    b.set(0, 2, -6, "j")
    G = {"L": "LLLL", "w": "wwww", "g": "wGGw", "d": "D.ww", "8": "8.ww", "h": "hSSS"}
    b.run_x(-4, -7, 0, "LgwwgwwdwwgwwgL", G)
    b.run_x(4, -7, 0, "LwgwwwwwwgwwwwL", G)
    b.run_z(-7, -3, 0, "wghwwgw", G)                              # z -3..3: the inglenook at z -1
    b.run_z(7, -3, 0, "wwwwwgw", G)
    b.set(5, 0, 4, "8")
    b.set(5, 1, 4, ".")
    for z in (-2, -1, 0):                                         # the chimney breast outside the end wall
        b.set(-8, -1, z, "F")
        for y in range(0, 17):
            b.set(-8, y, z, "S")
    for y in range(1, 17):
        b.set(-7, y, -1, "S")
    b.plan(0, """
        ?mm.QQQQQQQ...?
        ?.............?
        ?C..QQQQQQQ...?
        ?.............?
        ?.<P>.....<P>.?
        ?.............?
        ?.<P>.....<P>.?
    """, x0=-7, z1=3)
    for x in range(-3, 4):
        b.set(x, 1, 3, "Q")
    b.set(-4, 0, 3, "M")                                          # the stove and the oven for the pies and the stews
    b.set(4, 0, 3, "U")
    holes = stair(b, 6, -3, 0, "B", 5, rail=False)
    b.floor(4, -7, 7, -4, 4, holes=set(holes))
    T = {"L": "LLLL", "g": "WGGW", "W": "WWWW", "S": "SSSS"}
    b.run_x(-4, -7, 5, "LggLgWLgLWgLggL", T)
    b.run_x(4, -7, 5, "LgWLgWLWLWgLWgL", T)
    b.run_z(-7, -3, 5, "gWSLWWg", T)
    b.run_z(7, -3, 5, "ggLggLg", T)
    b.set(-7, 5, -1, "S"); b.set(-7, 6, -1, "S"); b.set(-7, 7, -1, "S"); b.set(-7, 8, -1, "S")
    b.floor(9, -7, 7, -4, 4)
    b.roof([("x", -7, 7, -4, 4, 9, 1), ("z", -5, -3, -4, -2, 10, 1, 9), ("z", 3, 5, -4, -2, 10, 1, 9)],
           windows={(-4, 10, -4), (-4, 11, -4), (4, 10, -4), (4, 11, -4), (7, 11, 0), (7, 12, 0)})
    for z in (-2, -1, 0):
        for y in range(9, 17):
            b.set(-8, y, z, "S")
    # ---- upstairs: the club room at the front, two rooms for travellers at the back
    b.plan(5, """
        ?C....WC...W..?
        ?..B..W..B.W..?
        ?WWWDWWWDWWW..?
        ?.............?
        ?.<P>.<P>QQ...?
        ?.............?
        ?.<P>.<P>.....?
    """, x0=-7, z1=3)
    for y in (6, 7, 8):
        for x in range(-6, 5):
            if not (x in (-3, 1) and y == 6):
                b.set(x, y, 1, "W")
        for z in (2, 3):
            b.set(-1, y, z, "W")
            b.set(4, y, z, "W")
    # ---- the beer garden: its fence and gate, its tables, its lamps
    for x in range(-8, 9):
        b.set(x, 0, 8, "P")
    for z in range(5, 8):
        b.set(-8, 0, z, "P")
        b.set(8, 0, z, "P")
    b.set(8, 0, 6, "0")
    for x in (-8, 8):
        b.set(x, 1, 8, "l")
        b.set(x, 1, 5, "l")
    for x in (-5, -1, 3):
        b.set(x - 1, 0, 6, "<"); b.set(x, 0, 6, "P"); b.set(x + 1, 0, 6, ">")
    for (x, y, z), c in list(b.g.items()):
        if c == "P" and b.get(x, y + 1, z) == "." and (b.get(x - 1, y, z) in "<>" or b.get(x + 1, y, z) in "<>" or y == 5):
            b.set(x, y + 1, z, "X")
    guard_holes(b, keep={(6, 5, 2)})
    auto_lamps(b)
    return b


@design
def tavern_grand():
    """The coaching inn: a front range over a carriage arch, two wings round a cobbled yard, a gallery of rooms."""
    b = Building("tavern_grand", 12, 11)
    b.header = [
        "The grand tavern: a coaching inn round a yard. A front range of stone and brick with a timber storey over it,",
        "a carriage arch through the middle under a gable, two wings back from it round a cobbled yard, a gallery on",
        "posts round the yard at the first floor with a stair up to it from the yard, stone chimneys at the ends and a",
        "lamp at every door. Ground floor: the taproom (its bar of seven casks with room for their tags, the barman's",
        "casks, tables, the hearth in the end wall), the parlour across the arch (tables, its own hearth), the games",
        "room in the left wing (tables, the music), the stables behind it (two stalls with their hay, the trough, gates",
        "onto the yard), the yard's tables and its serving counter of casks, the kitchen in the right wing (three",
        "smokers, two ovens, the hearth, the benches, the sink,",
        "the chests) and the brewhouse behind it (two brewing stands, two cauldrons, casks two high). Upstairs, off the",
        "gallery: eleven rooms for travellers, each with its bed, a chest and a lamp.",
        "Footprint: 21 wide x 21 deep on the ground (the front range 21 x 6, the wings 5 x 13, the yard 11 wide between",
        "them, its counter behind), 23 x 22 with the eaves; two storeys and the roofs, 17 layers.",
        "Needs: dressed stone and brick (the ground storey, the chimneys), rough stone (the yard), logs and planks, glass,",
        "hay.",
    ]
    # ---- the footings, the arch's road and the yard's cobbles
    b.footing(-11, 11, -10, -5)
    b.footing(-11, -6, -4, 8)
    b.footing(6, 11, -4, 8)
    for x in range(-5, 6):
        for z in range(-10, 11):
            if z >= -4 or abs(x) <= 1:
                b.set(x, -1, z, "F")
    # ---- the ground storey: stone and brick, the arch
    G = {"S": "SSSS", "g": "ZGGZ", "D": "D.ZZ", "a": "...S", "Z": "ZZZZ", "8": "8.ZZ", "h": "hSSS",
         "7": "7.ZZ", "Y": "Y.ZZ", "0": "0.ZZ", "w": "SGGS"}
    b.run_x(-10, -11, 0, "SggSgDgSgSaaaSgSgDgSggS", G)
    b.run_x(-5, -11, 0, "SZZZZSgZ8ZaaaZ8ZgSZZZZS", G)
    b.run_z(-11, -9, 0, "ghgZZggZgZgZZgZZZ", G)                   # z -9..7: the taproom's hearth at z -8
    b.run_z(11, -9, 0, "ghgZZZhZgZgZZgZZZ", G)                    # the parlour's hearth at -8, the kitchen's at -3
    b.run_z(-6, -4, 0, "ZZ7ZZSZ0ZZ0ZZ", G)                        # the left wing's yard wall (z -4..8)
    b.run_z(6, -4, 0, "ZZYZZSZZZYZZZ", G)
    b.run_x(8, -11, 0, "SZgZgS", G)
    b.run_x(8, 6, 0, "SgZgZS", G)
    for z in range(-9, -5):                                       # the arch's walls, a door either side
        for y in range(0, 4):
            b.set(-2, y, z, "S")
            b.set(2, y, z, "S")
    b.set(-2, 0, -7, "7"); b.set(-2, 1, -7, ".")
    b.set(2, 0, -7, "Y"); b.set(2, 1, -7, ".")
    # ---- the ground floor: the left wing (stables, games room), the right wing (brewhouse, kitchen), the front range
    b.plan(0, """
        ?yy..?
        ?y...?
        ?PPP.?
        ?y...?
        ?yy&.?
        ?WWWW?
        ?m.m.?
        ?<P>.?
        ?....?
        ?<P>.?
        ?....?
        ?<P>.?
    """, x0=-11, z1=7)
    b.plan(0, """
        ?QQQQ?
        ?....?
        ?....?
        ?I&I&?
        ?)...?
        ?WWDW?
        ?MM.U?
        ?....?
        ?.M.U?
        ?....?
        ?....?
        ?).&T?
    """, x0=6, z1=7)
    b.plan(0, """
        ?Q.......??????<P>....?
        ?QQQQQQQ.?????........?
        ?........?????.<P><P>.?
        ?.<P>.<P>?????<P>.<P>.?
    """, x0=-11, z1=-6)
    for y in (1, 2, 3):                                           # the wings' inner walls
        for x in range(-10, -6):
            b.set(x, y, 2, "W")
        for x in range(7, 11):
            if not (x == 9 and y == 1):
                b.set(x, y, 2, "W")
    for x in range(7, 11):
        b.set(x, 1, 7, "Q")
    b.set(-10, 1, -6, "Q")
    b.set(8, 0, -5, "D"); b.set(8, 1, -5, ".")                    # the kitchen's door to the parlour
    # ---- the floor over it all, and the gallery round the yard
    b.floor(4, -11, 11, -10, -5)
    b.floor(4, -11, -6, -5, 8)
    b.floor(4, 6, 11, -5, 8)
    for x in range(-5, 6):                                        # two to walk, one for the rail
        for z in (-4, -3, -2):
            if abs(x) <= 6 + z + 1 or z == -4 or abs(x) <= 5:
                b.set(x, 4, z, "f")
    for z in range(-2, 8):
        for x in (-5, -4, -3, 3, 4, 5):
            b.set(x, 4, z, "f")
    for x, z in ((-3, -2), (3, -2), (-3, 2), (3, 2), (-3, 5), (3, 5), (-3, 7), (3, 7), (-1, -2), (1, -2)):
        for y in range(0, 4):
            b.set(x, y, z, "L")
    for x in range(-3, 4):
        b.set(x, 5, -2, "P")
    for z in range(-1, 8):
        if z != 1:
            b.set(-3, 5, z, "P")
        b.set(3, 5, z, "P")
    for k in range(5):                                            # the stair up to the gallery from the yard
        b.set(-2, k, 5 - k, "v")
        for y in range(k):
            b.set(-2, y, 5 - k, "S")
    for z in (6, 8):                                              # tables in the yard, and its serving counter
        b.set(-1, 0, z, "<"); b.set(0, 0, z, "P"); b.set(1, 0, z, ">")
    for x in range(-2, 3):
        b.set(x, 0, 10, "Q")
    for x in (-3, 3):
        b.set(x, 0, 10, "P")
        b.set(x, 1, 10, "l")
    # ---- the upper storey: timber framing, the rooms' doors onto the gallery
    T = {"L": "LLLL", "g": "WGGW", "W": "WWWW", "8": "8.WW", "7": "7.WW", "Y": "Y.WW"}
    b.run_x(-10, -11, 5, "LggLggLggLgggLggLggLggL", T)
    b.run_x(-5, -11, 5, "LWWWWLg8gLg8gLg8gLWWWWL", T)
    b.run_z(-11, -9, 5, "gLWgLggLgLWgLgLgL", T)                   # z -9..7
    b.run_z(11, -9, 5, "gLWgLggLgLWgLgLgL", T)
    b.run_z(-6, -4, 5, "Lg7gLg7gLg7gL", T)                        # z -4..8
    b.run_z(6, -4, 5, "LgYgLgYgLgYgL", T)
    b.run_x(8, -11, 5, "LgWWgL", T)
    b.run_x(8, 6, 5, "LgWWgL", T)
    # ---- the rooms upstairs: five along the front range, three in each wing, each a bed (or two), a chest
    b.plan(5, """
        ?C..W.C..WC..W..C.W..C?
        ?...Y....W...W....Y...?
        ?.b.Wb..bWb.bWb..bW.b.?
        ?...W....W...W....W...?
    """, x0=-11, z1=-6)
    b.plan(5, """
        ?)...?
        ?.[..?
        ?....?
        ?WWWW?
        ?....?
        ?.[..?
        ?)...?
        ?WWWW?
        ?)...?
        ?....?
        ?.[..?
        ?....?
    """, x0=-11, z1=7)
    b.plan(5, """
        ?...(?
        ?..].?
        ?....?
        ?WWWW?
        ?....?
        ?..].?
        ?...(?
        ?WWWW?
        ?...(?
        ?....?
        ?..].?
        ?....?
    """, x0=6, z1=7)
    for y in (6, 7, 8):
        for z in range(-9, -5):
            for x in (-7, -2, 2, 7):
                if not (abs(x) == 7 and z == -7 and y == 6):
                    b.set(x, y, z, "W")
        for x in list(range(-10, -6)) + list(range(7, 11)):
            b.set(x, y, 0, "W")
            b.set(x, y, 4, "W")
    b.floor(9, -11, 11, -10, -5)
    b.floor(9, -11, -6, -5, 8)
    b.floor(9, 6, 11, -5, 8)
    # ---- brought in to twenty-one across on the ground: a place out of each wing and each end of the front range
    b.squeeze(drop_x=(-7, 7))
    for x, z, c in ((-7, 5, "."), (-7, 3, "."), (-8, 3, "&"), (-9, 3, "y"),          # the stable's way along by the gates
                    (-9, -2, "."), (-8, -2, "."), (-7, -2, "."),                     # the games room's door clear
                    (-1, 3, "<"), (0, 3, "P"), (1, 3, ">"),                          # and that table out in the yard,
                    (-1, 0, "<"), (0, 0, "P"), (1, 0, ">"), (-4, 10, "Q"), (4, 10, "Q")):  # another, the counter longer
        b.set(x, 0, z, c)
    # ---- the roofs: the front range, the wings, a gable over the arch; the chimneys
    b.roof([("x", -10, 10, -10, -5, 9, 1), ("z", -10, -6, -5, 8, 9, 1), ("z", 6, 10, -5, 8, 9, 1),
            ("z", -2, 2, -10, -7, 10, 1, 9)], windows={(0, 11, -10), (0, 12, -10), (-1, 11, -10), (1, 11, -10)})
    for x in (-10, 10):                                           # up the end walls from the taproom's and the parlour's hearths
        b.chimney(x, x, -8, -8, 4, 15)
    b.chimney(7, 8, -3, -2, 9, 14)                                # the kitchen's, up through the wing's roof
    for (x, y, z), c in list(b.g.items()):
        if c == "P" and y == 0 and b.get(x, y + 1, z) == "." and (b.get(x - 1, y, z) in "<>" or b.get(x + 1, y, z) in "<>"):
            b.set(x, y + 1, z, "X")
    for z in (-9, -7):                                            # lamps under the arch
        b.set(0, 3, z, "j")
    guard_holes(b, keep={(-3, 5, 1)})
    auto_lamps(b)
    return b

# ============================================================================ the bakery

@design
def bakery_large():
    """A brick bakery: two bow windows on the street, the shop, the bakehouse behind with a row of ovens under two
    chimneys, the baker's rooms and the flour loft above."""
    b = Building("bakery_large", 8, 8)
    b.header = [
        "The large bakery: a brick bakery of two storeys, a bow window either side of the door with the day's bread on",
        "show in it, a gable over the door, and two chimneys over the bakehouse. The shop: two counters of casks across",
        "it (room in front of each for its tag) and a cask in each bow window. Through the wall, the bakehouse: four",
        "ovens and two smokers along the back wall under the chimneys, the kneading benches in the middle, flour casks",
        "two high, the chests, the back door for the flour carts. A stair up the side to the baker's rooms (a table and",
        "chairs, a bed and its chest, a shelf of books) and the flour loft (casks, chests, sacks of meal).",
        "Footprint: 17 wide x 15 deep (walls 15 x 12, the bow windows a block out in front, eaves round); two storeys and",
        "the roof, 18 layers.",
        "Needs: brick in quantity, dressed stone, glass, logs and planks, hay (the meal sacks).",
    ]
    b.footing(-7, 7, -5, 6)
    for x in list(range(-6, -1)) + list(range(2, 7)):             # the bow windows' floors
        b.set(x, -1, -6, "S")
    G = {"q": "SSSS", "Z": "ZZZZ", "g": "ZGGS", "o": "...S", "d": "D.ZS", "8": "8.ZS"}
    b.run_x(-5, -7, 0, "qZoooZZdZZoooZq", G)
    b.run_x(6, -7, 0, "qZgZZZZ8ZZZgZZq", G)
    b.run_z(-7, -4, 0, "ggZZZZgZZZ", G)                           # z -4..5
    b.run_z(7, -4, 0, "ggZZZZZZZZ", G)
    for x0 in (-6, 2):                                            # the bow windows: glass on a stone riser under a hood
        b.run_x(-6, x0, 0, "qbbbq", {"q": "SSS=", "b": "SGG="})
    b.plan(0, """
        ?.UUUUQ.MM.C.(?
        ?Q............?
        ?Q...TT.TT....?
        ?Q............?
        ?WWWWWWDWWWWW.?
        ?.............?
        ?..QQQ...QQQ..?
        ?.............?
        ?.............?
        ?.............?
    """, x0=-7, z1=5)
    b.set(-4, 0, -6, "Q")
    b.set(4, 0, -6, "Q")
    for y in (1, 2, 3):
        for x in range(-6, 6):
            if not (x == 0 and y == 1):
                b.set(x, y, 1, "W")
    for z in (2, 4):
        b.set(-6, 1, z, "Q")
    holes = stair(b, 6, 0, 0, "B", 5, rail=False)
    b.floor(4, -7, 7, -5, 6, holes=set(holes))
    # ---- upstairs: brick, the baker's rooms at the front, the flour loft at the back
    U = {"q": "SSSS", "Z": "ZZZZ", "g": "ZGGZ"}
    b.run_x(-5, -7, 5, "qZgZgZZgZZgZgZq", U)
    b.run_x(6, -7, 5, "qZgZZgZZZgZZgZq", U)
    b.run_z(-7, -4, 5, "ggZggZZggZ", U)
    b.run_z(7, -4, 5, "ggZggZZggZ", U)
    b.floor(9, -7, 7, -5, 6)
    b.roof([("x", -7, 7, -5, 6, 9, 1), ("z", -2, 2, -5, -2, 9, 1)], wall="Z",
           windows={(0, 11, -5), (0, 10, -5), (-1, 10, -5), (1, 10, -5)})
    b.chimney(-5, -4, 2, 3, 9, 17)                                # up through the roof near its ridge, over the ovens
    b.chimney(1, 2, 2, 3, 9, 17)
    b.plan(5, """
        ?.Q.yy.yy.QQ..?
        ?)............?
        ?)............?
        ?.............?
        ?WWWWWWWWWDWW.?
        ?K...W........?
        ?.B..Y.<P>....?
        ?C...W........?
        ?....W.<P>....?
        ?....W........?
    """, x0=-7, z1=5)
    for y in (6, 7, 8):
        for x in range(-6, 6):
            if not (x == 3 and y == 6):
                b.set(x, y, 1, "W")
        for z in range(-4, 1):
            if not (z == -1 and y == 6):
                b.set(-2, y, z, "W")
    for (x, y, z), c in list(b.g.items()):
        if c == "P" and y == 5 and b.get(x, y + 1, z) == ".":
            b.set(x, y + 1, z, "X")
    guard_holes(b, keep={(6, 5, 5)})
    auto_lamps(b)
    return b


@design
def bakery_grand():
    """The grand bakery: a long shopfront under a canopy, the shop and its counters, a café corner, and the bakehouse
    across the back with a row of eight ovens under three chimneys."""
    b = Building("bakery_grand", 12, 11)
    b.header = [
        "The grand bakery: a long brick front of plate glass and stone piers under a cloth canopy, two gables over its",
        "two doors (the shop's and the café's), and three chimneys over the bakehouse behind. The shop: a counter of",
        "eight casks across it (room in front of each for its tag), shelves of casks and chests behind. The café corner:",
        "its own counter, eight tables, the terrace out front. Through the wall, the bakehouse: eight ovens and two",
        "smokers along the back wall under the chimneys, two rows of kneading benches, the flour store (casks two high,",
        "chests, sacks of meal) and the loading door to the yard. A stair up to the family's rooms (three bedrooms, the",
        "parlour) and the flour loft over the bakehouse.",
        "Footprint: 21 wide x 20 deep on the ground (walls 21 x 17, the paving in front), 23 x 21 with the canopy and",
        "eaves; two storeys and the roof, 21 layers.",
        "Needs: brick in quantity, dressed stone, glass, logs and planks, hay (the meal sacks), wool (the canopy).",
    ]
    b.footing(-11, 11, -7, 9)
    for x in range(-11, 12):                                      # the paving out front
        for z in (-10, -9, -8):
            b.set(x, -1, z, "S")
    G = {"S": "SSSS", "g": "SGGG", "d": "D.GS", "Z": "ZZZZ", "w": "ZGGS", "8": "8.ZS"}
    b.run_x(-7, -11, 0, "SgggSdSgggSSSgggSdSgggS", G)
    b.run_x(9, -11, 0, "SwwZwwZZZZZ8ZZZZwwZwwZS", G)
    b.run_z(-11, -6, 0, "wwZwwZZwwZZwwZZ", G)                     # z -6..8
    b.run_z(11, -6, 0, "wwZwwZZwwZZwwZZ", G)
    for x in range(-11, 12):                                      # the canopy, a cloth over it
        for z in (-8, -9):
            b.set(x, 4, z, "=")
            b.set(x, 5, z, "X")
    b.plan(0, "\n".join([
        "?UUUUUUUU.Q.MM.QQQQQQ.?",                                  # z 8: the ovens along the back wall
        "?.....................?",
        "?...TTTT.....TT....yy.?",
        "?.....................?",
        "?...TTTT.....TT....yy.?",
        "?.....................?",
        "?Q....................?",
        "?WWWWDWWWWWWWWWDWWWWWW?",                                  # z 1: the bakehouse wall
        "?.QCQ.QCQ.............?",                                  # z 0: the shop's shelves
        "?.....................?",
        "?.QQQQQQQQ..Q.........?",                                  # z -2: the shop's counter, the café's
        "?...........Q..<P>.<P>?",
        "?...........Q.........?",
        "?..............<P>.<P>?",
        "?.....................?",
    ]), x0=-11, z1=8)
    for x in range(-10, -1):
        if b.get(x, 0, 0) == "Q":
            b.set(x, 1, 0, "Q")
    for x in range(4, 10):
        b.set(x, 1, 8, "Q")
    for y in (1, 2, 3):
        for x in range(-10, 11):
            if not (x in (-6, 4) and y == 1):
                b.set(x, y, 1, "W")
    holes = stair(b, -10, -6, 0, "B", 5, rail=False)
    for x in (3, 9):                                              # the terrace's tables under the canopy
        b.set(x - 1, 0, -9, "<"); b.set(x, 0, -9, "P"); b.set(x + 1, 0, -9, ">")
    b.floor(4, -11, 11, -7, 9, corner="S", along_x="S", along_z="S", holes=set(holes))
    # ---- upstairs: brick, the family's rooms, the flour loft
    U = {"S": "SSSS", "Z": "ZZZZ", "g": "ZGGS"}
    b.run_x(-7, -11, 5, "SZgZgZgZgZZgZZgZgZgZgZS", U)
    b.run_x(9, -11, 5, "SZgZgZgZgZZZZZgZgZgZgZS", U)
    b.run_z(-11, -6, 5, "ggZggZZggZZggZZ", U)
    b.run_z(11, -6, 5, "ggZggZZggZZggZZ", U)
    b.floor(9, -11, 11, -7, 9, corner="S", along_x="S", along_z="S")
    b.plan(5, "\n".join([
        "?QQ.yy.yy.QQ.QQ.yy.yy.?",                                  # z 8: the flour loft
        "?.....................?",
        "?)...................(?",
        "?)...................(?",
        "?.....................?",
        "?.....................?",
        "?.....................?",
        "?WDWWWWWWWWWWWWWWWWWDW?",                                  # z 1
        "?..W...CW...CW...CW..K?",                                  # z 0: three bedrooms, the linen room
        "?..W.B..W.B..W.B..W..K?",
        "?..W....W....W....W..K?",
        "?..WWWDWWWWDWWWWDWWWDW?",                                  # z -3
        "?.....................?",
        sym("?..<P>.<P>.", "."),                                    # the parlour
        "?.....................?",
    ]), x0=-11, z1=8)
    for y in (6, 7, 8):
        for x in range(-10, 11):
            if not (x in (-9, 9) and y == 6):
                b.set(x, y, 1, "W")
            if x >= -8 and not (x in (-5, 0, 5, 9) and y == 6):
                b.set(x, y, -3, "W")
        for x in (-8, -3, 2, 7):
            for z in (-2, -1, 0):
                b.set(x, y, z, "W")
    for (x, y, z), c in list(b.g.items()):
        if c == "P" and y in (0, 5) and b.get(x, y + 1, z) == ".":
            b.set(x, y + 1, z, "X")
    # ---- brought in to twenty-one across on the ground: a place out either side of the middle
    b.squeeze(drop_x=(-1, 1))
    b.set(0, 5, -1, "B")                                          # the middle bedroom's bed, moved over
    b.roof([("x", -10, 10, -7, 9, 9, 1), ("z", -7, -3, -7, -3, 9, 1), ("z", 3, 7, -7, -3, 9, 1)], wall="Z",
           windows={(-5, 10, -7), (-5, 11, -7), (5, 10, -7), (5, 11, -7), (-6, 10, -7), (-4, 10, -7), (4, 10, -7),
                    (6, 10, -7)})
    for x in (-8, -3, 1):                                         # up through the roof near its ridge, over the ovens
        b.chimney(x, x + 1, 3, 4, 9, 19)
    guard_holes(b, keep={(-9, 5, -1)})
    auto_lamps(b)
    return b

# ============================================================================ the brewery

@design
def brewery_large():
    """A stone brewhouse with its malt-kiln tower: the taproom at the front, the coppers and their stands behind, the
    malt floor above, a yard of casks beside the tower."""
    b = Building("brewery_large", 8, 8)
    b.header = [
        "The large brewery: a brewhouse of dressed stone under a steep roof, its malt kiln a brick tower with stone",
        "quoins at the front corner under a pyramid roof, a brick chimney over the coppers, and a fenced yard of casks behind the tower with",
        "a gate to the street. The taproom at the front: a counter of six casks (room for each one's tag), the casks and",
        "chests behind it, two tables. Through the wall the brewhouse: four brewing stands each beside its copper (a",
        "cauldron), racks of casks two high, the chest of finished brews, the back door, the door out to the cask yard",
        "and the stair up. In the tower, the kiln (two ovens) and over it the drying floor. Upstairs, the malt floor:",
        "heaps of malt (hay), the grain chests. The yard: casks in rows.",
        "Footprint: 17 wide x 15 deep (the brewhouse 12 x 12, the tower 4 x 4 at its front corner, the yard behind it,",
        "eaves round); two storeys, the tower and its roof, 20 layers.",
        "Needs: dressed stone in quantity, brick (the chimney), logs and planks, glass, hay.",
    ]
    b.footing(-7, 4, -5, 6)
    b.footing(4, 7, -5, -2)
    G = {"S": "SSSS", "g": "SGGS", "d": "D.SS", "8": "8.SS", "Y": "Y.SS", "7": "7.SS"}
    b.run_x(-5, -7, 0, "SgSgSSdSgSSgSgS", G)                      # x -7..7: the brewhouse's front and the tower's
    b.run_x(6, -7, 0, "SgSgS8SgSgSS", G)                          # x -7..4
    b.run_z(-7, -4, 0, "ggSggSSggS", G)                           # z -4..5
    b.run_z(4, -4, 0, "YSS7SSSS7S", G)                            # z -4..5: the kiln's door, the yard's
    b.run_z(7, -4, 0, "gg", G)                                    # the tower's side (z -4..-3)
    b.run_x(-2, 4, 0, "SSSS", G)                                  # the tower's back wall (x 4..7)
    b.set(4, 0, -4, "Y"); b.set(4, 1, -4, ".")
    b.set(4, 0, -1, "S"); b.set(4, 1, -1, "S")
    b.set(4, 0, 4, "7"); b.set(4, 1, 4, ".")
    b.plan(0, """
        ?&I&I.&I&IC?
        ?..........?
        ?.......QQQ?
        ?..........?
        ?WWWWDWWWWW?
        ?QCQ.....QC?
        ?..........?
        ?..QQQ.QQQ.?
        ?..........?
        ?.<P>......?
    """, x0=-7, z1=5)
    for x in (-6, 1, 2, 3):
        if b.get(x, 0, 3) == "Q" or b.get(x, 0, 0) == "Q":
            pass
    for x in (1, 2, 3):
        b.set(x, 1, 3, "Q")
    b.set(-6, 1, 0, "Q"); b.set(2, 1, 0, "Q")
    for y in (1, 2, 3):
        for x in range(-6, 4):
            if not (x == -2 and y == 1):
                b.set(x, y, 1, "W")
    b.set(5, 0, -3, "U"); b.set(6, 0, -3, "U")                    # the kiln
    holes = set()
    for k in range(5):                                            # the stair, rising to the left along the brewhouse
        x = -1 - k
        b.set(x, k, 3, "<")
        for y in range(k):
            b.set(x, y, 3, "S")
        if 1 <= k <= 3:
            holes.add((x, 3))
    b.floor(4, -7, 4, -5, 6, holes=holes)
    b.floor(4, 4, 7, -5, -2, corner="S", along_x="S", along_z="S")
    # ---- upstairs: the malt floor; the tower's drying floor
    U = {"S": "SSSS", "g": "SGGS", "Y": "Y.SS"}
    b.run_x(-5, -7, 5, "SgSgSSgSgSSgSgS", U)
    b.run_x(6, -7, 5, "SgSgSSgSgSSS", U)
    b.run_z(-7, -4, 5, "ggSggSSggS", U)
    b.run_z(4, -4, 5, "YSSSSSSSSS", U)
    b.run_z(7, -4, 5, "gg", U)
    b.run_x(-2, 4, 5, "SSSS", U)
    b.floor(9, -7, 4, -5, 6)
    b.roof([("x", -7, 4, -5, 6, 9, 1)], wall="S")
    b.roof([("hip", 4, 7, -5, -2, 16, 1)], wall="S", open_cells={(x, -1) for x in range(3, 9)})
    T = {"S": "SSSSSSS", "g": "SGGSGGS"}                          # the tower up past the roof, two tiers of windows
    b.run_x(-5, 4, 9, "SggS", T)
    b.run_x(-2, 4, 9, "SggS", T)
    b.run_z(4, -4, 9, "gg", T)
    b.run_z(7, -4, 9, "gg", T)
    for x in (5, 6):                                              # the tower's own floors
        for z in (-4, -3):
            for y in range(9, 16):
                b.set(x, y, z, ".")
            b.set(x, 9, z, "f")
            b.set(x, 16, z, "f")
    b.chimney(-4, -3, 4, 4, 9, 16)
    for (x, y, z), c in list(b.g.items()):                        # the tower in brick, stone at its corners
        if 4 <= x <= 7 and -5 <= z <= -2 and c == "S" and (x in (4, 7) or z in (-5, -2)) and not (x in (4, 7) and z in (-5, -2)):
            if not (x == 4 and y < 9):
                b.set(x, y, z, "Z")
    b.plan(5, """
        ?yy.yy.yy..?
        ?..........?
        ?..........?
        ?..........?
        ?yy.yy.yy..?
        ?..........?
        ?CC.yy.yy..?
        ?..........?
        ?)........(?
        ?).........?
    """, x0=-7, z1=5)
    b.set(5, 5, -3, "U")                                          # the drying floor's stove
    # ---- the cask yard: its fence, its gate, its casks
    for z in range(-1, 7):
        b.set(7, 0, z, "P")
    for x in (5, 6):
        b.set(x, 0, 6, "P")
    b.set(7, 0, 2, "0")
    b.set(7, 1, -1, "l"); b.set(7, 1, 6, "l")
    for z in (1, 5):
        b.set(5, 0, z, "Q"); b.set(6, 0, z, "Q")
    for (x, y, z), c in list(b.g.items()):
        if c == "P" and y == 0 and b.get(x, y + 1, z) == "." and (b.get(x - 1, y, z) in "<>" or b.get(x + 1, y, z) in "<>"):
            b.set(x, y + 1, z, "X")
    guard_holes(b, keep={(-6, 5, 3)})
    auto_lamps(b)
    return b


@design
def brewery_grand():
    """The great brewery: a long stone brewhouse, its tall brick kiln tower, a taproom of tables, coppers and stands
    down the hall, the cask cellar, the malt floor and a yard of casks."""
    b = Building("brewery_grand", 12, 11)
    b.header = [
        "The grand brewery: a long brewhouse of dressed stone under a steep roof with two brick chimneys over its",
        "coppers and two dormers, its malt kiln a tall brick tower with stone quoins and a pyramid roof at the front",
        "corner, and a fenced yard of casks behind the tower with gates to the street. The taproom at the front: a",
        "counter of eight casks (room for each one's tag), the barman's casks and chests, six tables. Through the wall,",
        "the brewhouse hall: eight brewing stands each beside its copper, racks of casks two high, the chests of",
        "finished brews, the back door. In the tower, the kiln (three ovens) and the drying floor over it. A stair up to",
        "the malt floor (heaps of malt, the grain chests) and the hop loft.",
        "Footprint: 21 wide x 16 deep on the ground (the brewhouse 16 x 16, the tower 5 x 5 at its front corner, the",
        "cask yard behind it), 22 x 18 with the eaves; two storeys, the tower and its roof, 24 layers.",
        "Needs: dressed stone in quantity, brick (the tower, the chimneys), logs and planks, glass, hay.",
    ]
    b.footing(-11, 6, -7, 8)
    b.footing(6, 10, -7, -3)
    G = {"S": "SSSS", "g": "SGGS", "d": "D.SS", "8": "8.SS", "Y": "Y.SS", "7": "7.SS", "Z": "ZZZZ", "w": "ZGGZ"}
    b.run_x(-7, -11, 0, "SgSgSgSgdgSgSgSgSS", G)                  # x -11..6
    b.run_x(8, -11, 0, "SgSgSgSgS8SgSgSgSS", G)
    b.run_z(-11, -6, 0, "ggSggSSggSSggS", G)                      # z -6..7
    b.run_z(6, -6, 0, "SYSSSSSSS7SSSS", G)                        # the kiln's door, the yard's
    b.run_x(-7, 7, 0, "ZwZS", G)                                  # the tower (x 6..10, z -7..-3)
    b.run_z(10, -6, 0, "www", G)
    b.run_x(-3, 6, 0, "SZZZS", G)
    b.plan(0, "\n".join([
        "?&I&I&I&I.I&I&I&I?",                                       # z 7: the coppers and their stands
        "?................?",
        "?..QQQ...QQQ.QQQ.?",                                       # z 5: racks of casks
        "?................?",
        "?..QQQ...QQQ.QQQ.?",
        "?................?",
        "?WWWWWWWDWWWWWWWW?",                                       # z 1: the taproom wall
        "?QCQQCQ.....QCQQC?",                                       # z 0: the barman's casks and chests
        "?................?",
        "?...QQQQQQQQ.....?",                                       # z -2: the taproom counter
        "?................?",
        "?.<P>.<P>..<P>...?",
        "?................?",
        "?.<P>.....<P>.<P>?",
    ]), x0=-11, z1=7)
    for (x, y, z), c in list(b.g.items()):
        if c == "Q" and y == 0 and z in (0, 3, 5) and b.get(x, 1, z) == ".":
            b.set(x, 1, z, "Q")
    for y in (1, 2, 3):
        for x in range(-10, 6):
            if not (x == -3 and y == 1):
                b.set(x, y, 1, "W")
    for x in (7, 8, 9):
        b.set(x, 0, -4, "U")                                      # the kiln
    holes = set()
    for k in range(5):                                            # the stair, rising to the left along the taproom wall
        x = 4 - k
        b.set(x, k, 2, "<")
        for y in range(k):
            b.set(x, y, 2, "S")
        if 1 <= k <= 3:
            holes.add((x, 2))
    b.floor(4, -11, 6, -7, 8, holes=holes)
    b.floor(4, 6, 10, -7, -3, corner="S", along_x="S", along_z="S")
    # ---- upstairs: stone, the malt floor and the hop loft; the tower's drying floor
    U = {"S": "SSSS", "g": "SGGS", "Y": "Y.SS", "Z": "ZZZZ", "w": "ZGGZ"}
    b.run_x(-7, -11, 5, "SgSgSgSgSgSgSgSgSS", U)
    b.run_x(8, -11, 5, "SgSgSgSgSgSgSgSgSS", U)
    b.run_z(-11, -6, 5, "ggSggSSggSSggS", U)
    b.run_z(6, -6, 5, "SYSSSSgSSgSSgS", U)
    b.run_x(-7, 7, 5, "ZwZS", U)
    b.run_z(10, -6, 5, "www", U)
    b.run_x(-3, 6, 5, "SZZZS", U)
    b.floor(9, -11, 6, -7, 8)
    b.roof([("x", -11, 6, -7, 8, 9, 1), ("z", -4, -2, -7, -5, 10, 1, 9), ("z", 2, 4, -7, -5, 10, 1, 9)], wall="S",
           windows={(-3, 10, -7), (-3, 11, -7), (3, 10, -7), (3, 11, -7)})
    for z in range(-8, -2):                                       # the brewhouse roof cut back where the tower rises
        for y in range(9, 18):
            if b.get(7, y, z) != "." and z <= -3:
                b.set(7, y, z, ".")
    T = {"S": "SSSSSSSSSSS", "Z": "ZZZZZZZZZZZ", "w": "ZZGGZZGGZZZ"}  # the tower, up past the roof
    b.run_x(-7, 6, 9, "SZwZS", T)
    b.run_x(-3, 6, 9, "SZwZS", T)
    b.run_z(6, -6, 9, "ZwZ", T)
    b.run_z(10, -6, 9, "ZwZ", T)
    for x in (7, 8, 9):
        for z in (-6, -5, -4):
            for y in range(9, 19):
                b.set(x, y, z, ".")
            b.set(x, 9, z, "f")
            b.set(x, 14, z, "f")
            b.set(x, 19, z, "f")
    b.roof([("hip", 6, 10, -7, -3, 19, 1)], wall="Z")
    for x0 in (-8, 0):
        b.chimney(x0, x0 + 1, 2, 3, 9, 19)
    b.plan(5, "\n".join([
        "?yy.yy.yy.yy.yy..?",                                       # z 7: the hop loft
        "?................?",
        "?)..............(?",
        "?)...............?",
        "?yy.yy.yy.yy.yy..?",
        "?................?",
        "?................?",
        "?................?",
        "?yy.yy.yy.yy.....?",                                       # the malt floor
        "?................?",
        "?yy.yy.yy.yy.....?",
        "?................?",
        "?CC..CC..CC......?",
        "?................?",
    ]), x0=-11, z1=7)
    b.set(8, 5, -4, "U")                                          # the drying floor's stove
    # ---- the cask yard: its fence, its gate, its casks
    for z in range(-2, 9):
        b.set(11, 0, z, "P")
    for x in range(7, 11):
        b.set(x, 0, 8, "P")
    b.set(11, 0, 1, "0")
    b.set(11, 1, -2, "l"); b.set(11, 1, 8, "l")
    for z in (0, 2, 4, 6):
        b.set(8, 0, z, "Q"); b.set(9, 0, z, "Q")
    for (x, y, z), c in list(b.g.items()):
        if c == "P" and y == 0 and b.get(x, y + 1, z) == "." and (b.get(x - 1, y, z) in "<>" or b.get(x + 1, y, z) in "<>"):
            b.set(x, y + 1, z, "X")
    # ---- brought in to twenty-one across on the ground: two bays out of the brewhouse, and centred on the lot
    b.squeeze(drop_x=(-10, -6))
    b.shift(dx=-1)
    guard_holes(b, keep={(-2, 5, 2)})
    auto_lamps(b)
    return b

# ============================================================================ the inn

def porch(b, z, w=2):
    """A gabled porch on two posts before a door in the front wall at z + 2: a lamp under its beam."""
    for x in (-w, w):
        for y in (0, 1, 2):
            b.set(x, y, z, "L")
    for zz in (z, z + 1):
        b.set(-w, 3, zz, ">"); b.set(w, 3, zz, "<")
        b.set(-w + 1, 4, zz, ">"); b.set(w - 1, 4, zz, "<")
        b.set(0, 5, zz, "_")
        b.set(0, 4, zz, "W")
    for x in range(-w + 1, w):
        b.set(x, 3, z, "-")
    b.set(0, 2, z, "j")


@design
def inn_large():
    """A timber inn of two storeys: the hall and its register, a dining room, a lounge with its hearth, the kitchen;
    six guest rooms upstairs off a corridor, the stair in its own hall along the back."""
    b = Building("inn_large", 8, 8)
    b.header = [
        "The large inn: a long timber-framed inn of two storeys on a stone footing under a steep roof with two dormers,",
        "a step and a lamp at the door, a stone chimney up the right end from the lounge's hearth. Ground",
        "floor: the hall with the register on its desk, the dining room (three tables, a chair either side), the lounge",
        "(its hearth, two tables), the kitchen behind (an oven, a smoker, the bench, the sink, the larder cask, a chest)",
        "and the innkeeper's room (a bed, a chest, a shelf of books); along the back, the stair hall and the back door.",
        "Upstairs, off a corridor down the middle: six guest rooms, two beds in each with a chest between them, a lamp.",
        "Footprint: 17 wide x 17 deep (walls 15 x 15, the step and the chimney, eaves round); two storeys and the roof,",
        "19 layers.",
        "Needs: logs and planks in quantity, dressed stone (the footing, the chimney), glass.",
    ]
    b.footing(-7, 7, -7, 7)
    b.set(0, -1, -8, "k")
    G = {"L": "LLLL", "g": "wGGw", "d": "D.ww", "8": "8.ww", "h": "hSSS", "w": "wwww"}
    b.run_x(-7, -7, 0, "LggLggLdLggLggL", G)
    b.run_x(7, -7, 0, "LgwLgwLwLgwg8gL", G)
    b.run_z(-7, -6, 0, "ggLggLggLggLg", G)                        # z -6..6
    b.run_z(7, -6, 0, "gghggLggLggLg", G)                         # the lounge's hearth at z -4
    b.set(8, -1, -4, "F")
    for y in range(0, 19):                                        # the chimney up the end wall
        b.set(8, y, -4, "S")
    b.plan(0, """
        ?.............?
        ?DWWWWWWWWDWW?
        ?...WUM.T&W..K?
        ?...W.....W.B.?
        ?...Wc...QW..(?
        ?WDWWWWDWWWWDW?
        ?.............?
        ?.<P>.....<P>.?
        ?.............?
        ?.<P>......<P>?
        ?........5....?
        ?.<P>.........?
        ?.............?
    """.replace("?DWWWWWWWWDWW?", "?DWWWWWWWWWDWW?"), x0=-7, z1=6)
    for y in (1, 2, 3):
        for x in range(-6, 7):
            if not (x in (-5, 0, 5) and y == 1):
                b.set(x, y, 1, "W")
            if not (x in (-6, 4) and y == 1):
                b.set(x, y, 5, "W")
        for z in (2, 3, 4):
            b.set(-3, y, z, "W")
            b.set(3, y, z, "W")
    holes = set()
    for k in range(5):                                            # the stair up the back, rising to the right
        x = -5 + k
        b.set(x, k, 6, ">")
        for y in range(k):
            b.set(x, y, 6, "W")
        if 1 <= k <= 3:
            holes.add((x, 6))
    b.floor(4, -7, 7, -7, 7, holes=holes)
    T = {"L": "LLLL", "g": "WGGW", "W": "WWWW"}
    b.run_x(-7, -7, 5, "LggLggLgLggLggL", T)
    b.run_x(7, -7, 5, "LggLggLWLggLggL", T)
    b.run_z(-7, -6, 5, "gLgLgLgLgLgLg", T)
    b.run_z(7, -6, 5, "gLgLgLgLgLgLg", T)
    b.floor(9, -7, 7, -7, 7)
    b.roof([("x", -7, 7, -7, 7, 9, 1), ("z", -5, -3, -7, -5, 10, 1, 9), ("z", 3, 5, -7, -5, 10, 1, 9)],
           windows={(-4, 10, -7), (-4, 11, -7), (4, 10, -7), (4, 11, -7), (-7, 12, 0), (7, 12, 0)})
    for y in range(9, 19):
        b.set(8, y, -4, "S")
    # ---- upstairs: six rooms off the corridor down the middle
    b.plan(5, """
        ?.............?
        ?WWWWWW.WWWWWW?
        ?.[...W.W...].?
        ?)....Y.Y....(?
        ?.[...W.W...].?
        ?WWWWWW.WWWWWW?
        ?.[...W.W...].?
        ?)....Y.Y....(?
        ?.[...W.W...].?
        ?WWWWWW.WWWWWW?
        ?.[...W.W...].?
        ?)....Y.Y....(?
        ?.[...W.W...].?
    """, x0=-7, z1=6)
    for y in (6, 7, 8):
        for x in range(-6, 7):
            if x != 0:
                for z in (-3, 1, 5):
                    b.set(x, y, z, "W")
        for z in range(-6, 5):
            for x in (-1, 1):
                if not (z in (-5, -1, 3) and y == 6) and z not in (-3, 1):
                    b.set(x, y, z, "W")
    for (x, y, z), c in list(b.g.items()):
        if c == "P" and y == 0 and b.get(x, y + 1, z) == ".":
            b.set(x, y + 1, z, "X")
    guard_holes(b, keep={(0, 5, 6)})
    auto_lamps(b)
    return b



def guest_floor(b, y):
    """A floor of guest rooms at layer y: a corridor down the middle (x 0), four rooms either side, two beds in each
    with their heads to the outer wall and a chest between them, the door onto the corridor."""
    rows = []
    for z in range(6, -9, -1):
        if z in (3, -1, -5):
            rows.append("?" + "W" * 9 + "W.W" + "W" * 9 + "?")
            continue
        top = z in (6, 2, -2, -6)
        bottom = z in (4, 0, -4, -8)
        mid = z in (5, 1, -3, -7)
        if top or bottom:
            rows.append("?.[" + "." * 7 + "W.W" + "." * 7 + "].?")
        else:
            rows.append("?)" + "." * 8 + "Y.Y" + "." * 8 + "(?")
    b.plan(y, "\n".join(rows), x0=-11, z1=6)
    for yy in (y + 1, y + 2, y + 3):
        for x in range(-10, 11):
            if x != 0:
                for z in (-5, -1, 3):
                    b.set(x, yy, z, "W")
                if x not in (-1, 1):
                    b.set(x, yy, 7, "W")
        for z in range(-8, 7):
            for x in (-1, 1):
                if z not in (-5, -1, 3) and not (z in (5, 1, -3, -7) and yy == y + 1):
                    b.set(x, yy, z, "W")
    for x in range(-10, 11):
        if x != 0:
            b.set(x, y, 7, "W")


@design
def inn_grand():
    """The grand hotel: three storeys of stone and brick, a pillared porch, the lobby and its desks, the dining room,
    the lounge, the kitchen and the office; sixteen guest rooms over them off two corridors; the stairs along the back."""
    b = Building("inn_grand", 12, 11)
    b.header = [
        "The grand inn: the hotel. Three storeys, dressed stone below and brick above with stone quoins and string",
        "courses, a pillared porch with lamps at the door, a hipped roof with a gable over the middle and two chimneys.",
        "Ground floor: the lobby with two desks and their registers, the dining room (nine tables, a chair either side),",
        "the lounge (its hearth, four tables), the kitchen behind (two ovens, two smokers, two benches, two sinks, the",
        "larder casks, the chests), the manager's office (desk, books, the strong chest) and the back hall with its door.",
        "The stairs climb along the back, one flight over the other. The first and second floors: a corridor down the",
        "middle of each, eight guest rooms off it, two beds in each with a chest between them and a lamp.",
        "Footprint: 21 wide x 21 deep on the ground (walls 21 x 19, the porch in front), 23 x 22 with the eaves; three",
        "storeys and the roof, 23 layers.",
        "Needs: dressed stone and brick in quantity, glass, logs and planks.",
    ]
    b.footing(-11, 11, -9, 10)
    b.set(0, -1, -10, "k")
    porch(b, -11, 3)
    G = {"S": "SSSS", "g": "SGGS", "d": "D.SS", "8": "8.SS", "h": "hSSS"}
    b.run_x(-9, -11, 0, "SgSgSgSgSgSdSgSgSgSgSgS", G)
    b.run_x(10, -11, 0, "SgSgSgSgSgSSSgSgSgS8SgS", G)
    b.run_z(-11, -8, 0, "gSgSgSgSgSgSgSgSSS", G)                  # z -8..9
    b.run_z(11, -8, 0, "gShSgSgSgSgSgSgSSS", G)                   # the lounge's hearth at z -6
    b.plan(0, "\n".join([
        "?.....................?",                                  # z 9: the stair strip
        "?.....................?",
        "?WWWWWWWWW...WWWWWWWWW?",                                  # z 7
        "?UUMM.TT.W...W...KKK.C?",                                  # z 6: the kitchen, the office
        "?........W...W..r.....?",
        "?QQ..&&..W...W........?",
        "?C.......W...W........?",
        "?........W...W.......(?",
        "?WWWDWWWWW...WWWWWDWWW?",                                  # z 1
        "?......W.......W......?",
        "?<P><P>W.......W.<P>..?",                                  # z -1: the dining room, the lobby, the lounge
        "?......Y.......Y......?",
        "?<P><P>W.......W.<P>..?",
        "?......W.6...5.W......?",
        "?<P><P>W.......W.<P>..?",
        "?......W.......W......?",
        "?<P><P>W.......W.<P>..?",
        "?......W.......W......?",
    ]), x0=-11, z1=9)
    for y in (1, 2, 3):
        for x in range(-10, 11):
            if abs(x) >= 2 and not (abs(x) == 7 and y == 1):
                b.set(x, y, 1, "W")
            if abs(x) >= 2:
                b.set(x, y, 7, "W")
        for z in range(2, 7):
            b.set(-2, y, z, "W")
            b.set(2, y, z, "W")
        for z in range(-8, 1):
            if not (z == -2 and y == 1):
                b.set(-4, y, z, "W")
                b.set(4, y, z, "W")
    holes4, holes9 = set(), set()
    for k in range(5):                                            # the stairs along the back, one flight over the other
        x = 5 - k
        b.set(x, k, 9, "<")
        for y in range(k):
            b.set(x, y, 9, "S")
        if 1 <= k <= 3:
            holes4.add((x, 9))
    b.floor(4, -11, 11, -9, 10, corner="S", along_x="S", along_z="S", holes=holes4)
    for k in range(5):
        x = -5 + k
        b.set(x, 5 + k, 9, ">")
        for y in range(5, 5 + k):
            b.set(x, y, 9, "W")
        if 1 <= k <= 3:
            holes9.add((x, 9))
    b.floor(9, -11, 11, -9, 10, corner="S", along_x="S", along_z="S", holes=holes9)
    b.floor(14, -11, 11, -9, 10, corner="S", along_x="S", along_z="S")
    U = {"Q": "SSSS", "Z": "ZZZZ", "g": "ZGGZ"}
    for y0 in (5, 10):
        b.run_x(-9, -11, y0, "QZgZgZgZgZgZgZgZgZgZgZQ", U)
        b.run_x(10, -11, y0, "QZgZgZgZgZgZgZgZgZgZgZQ", U)
        b.run_z(-11, -8, y0, "gZgZgZgZgZgZgZgZgZ", U)
        b.run_z(11, -8, y0, "gZgZgZgZgZgZgZgZgZ", U)
        guest_floor(b, y0)
    # ---- brought in to twenty-one each way on the ground: a place out of each side, a row out of the front rooms
    b.squeeze(drop_x=(-8, 8), drop_z=(-8,))
    b.roof([("hip", -10, 10, -8, 10, 14, 1, None, 19), ("z", -3, 3, -8, -6, 14, 1)], wall="Z",
           windows={(0, 15, -8), (0, 16, -8), (0, 17, -8), (-1, 15, -8), (1, 15, -8)})
    b.chimney(-8, -7, 5, 5, 14, 21)
    b.chimney(10, 10, -6, -6, 4, 20)                              # up the end wall from the lounge's hearth
    for (x, y, z), c in list(b.g.items()):
        if c == "P" and y == 0 and b.get(x, y + 1, z) == "." and (b.get(x - 1, y, z) in "<>" or b.get(x + 1, y, z) in "<>"):
            b.set(x, y + 1, z, "X")
    guard_holes(b, keep={(0, 5, 9), (0, 10, 9), (-6, 5, 9)})
    b.lamps(13, [(-9, 8), (-6, 8)])                               # the back halls' far ends, beyond the stairs' wells
    b.lamps(8, [(9, 8), (6, 8)])
    auto_lamps(b, want=10, limit=160)
    return b

# ============================================================================ the smithy

def forge(b, x0, z0, top):
    """A forge block four across and two deep at (x0.., z0..): an oven at each corner, its mouth to the hall, brick
    between and over them, and the stack out of its middle up through the roof to `top`."""
    for dx, dz, c in ((0, 0, "U"), (3, 0, "U"), (0, 1, "1"), (3, 1, "1")):
        b.set(x0 + dx, 0, z0 + dz, c)
    for dz in (0, 1):
        for dx in (1, 2):
            b.set(x0 + dx, 0, z0 + dz, "Z")
        for y in (1, 2, 3):
            for dx in range(4):
                b.set(x0 + dx, y, z0 + dz, "Z")
    b.chimney(x0 + 1, x0 + 2, z0, z0 + 1, 4, top)


@design
def smithy_large():
    """A stone forge hall: the counter at the front, a forge of four ovens in the middle with its stack through the
    ridge, anvils and grindstones round it, the smith's rooms and the iron store above."""
    b = Building("smithy_large", 8, 8)
    b.header = [
        "The large smithy: a forge hall of rough stone with stone quoins, a timber-framed storey over it under a hipped",
        "roof, a brick forge in the middle of the hall with an oven at each of its corners and its great stack up through",
        "the roof, lamps at the door.",
        "Ground floor: the counter at the front (six casks with room for their tags, the finished work on them), the",
        "forge, three anvils and two grindstones round it, the quench (two cauldrons), the coal casks two high, the",
        "tool chests and the benches. The stair up to the smith's rooms (a bed, a chest, a table) and the iron store",
        "(chests, casks).",
        "Footprint: 17 wide x 15 deep (walls 15 x 12, eaves round); two storeys and the roof, 19 layers.",
        "Needs: rough and dressed stone, brick (the forge and its stack), logs and planks, glass, iron (the anvils).",
    ]
    b.footing(-7, 7, -5, 6)
    G = {"S": "SSSS", "w": "wwww", "g": "wGGw", "d": "D.ww", "8": "8.ww"}
    b.run_x(-5, -7, 0, "SgwgwgwdwgwgwgS", G)
    b.run_x(6, -7, 0, "SgwgwgwSwgwgwgS", G)
    b.set(0, 0, 6, "8"); b.set(0, 1, 6, ".")
    b.run_z(-7, -4, 0, "gwgwgwgwgw", G)                           # z -4..5
    b.run_z(7, -4, 0, "gwwwwwgwgw", G)
    b.plan(0, """
        ?C.&.....&.TT.?
        ?.............?
        ?.V........V..?
        ?Q............?
        ?Q............?
        ?Q.a...a...a..?
        ?.............?
        ?...QQQ.QQQ...?
        ?.............?
        ?.............?
    """, x0=-7, z1=5)
    forge(b, -2, 2, 18)
    for z in (0, 1, 2):
        b.set(-6, 1, z, "Q")
    holes = stair(b, 6, -1, 0, "B", 5, rail=False)
    b.floor(4, -7, 7, -5, 6, holes=set(holes))
    for x in (-1, 0):
        for z in (2, 3):
            b.set(x, 4, z, "Z")
    U = {"L": "LLLL", "g": "WGGW", "W": "WWWW"}
    b.run_x(-5, -7, 5, "LggLgWLgLWgLggL", U)
    b.run_x(6, -7, 5, "LggLgWLWLWgLggL", U)
    b.run_z(-7, -4, 5, "gLggLgLggL", U)
    b.run_z(7, -4, 5, "gLggLgLggL", U)
    b.floor(9, -7, 7, -5, 6)
    b.roof([("hip", -7, 7, -5, 6, 9, 1)])
    b.chimney(-1, 0, 2, 3, 4, 18)
    b.plan(5, """
        ?..C.QQ..KK...?
        ?.[...........?
        ?.....??......?
        ?.....??......?
        ?.............?
        ?.<P>.........?
        ?.............?
        ?)...........(?
        ?)...........(?
        ?.............?
    """, x0=-7, z1=5)
    for (x, y, z), c in list(b.g.items()):
        if c == "P" and y == 5 and b.get(x, y + 1, z) == ".":
            b.set(x, y + 1, z, "X")
    guard_holes(b, keep={(6, 5, 4)})
    auto_lamps(b)
    return b


@design
def smithy_grand():
    """The great smithy: the ironmonger's shop across the front, a forge hall two storeys high behind it with two
    forges and their stacks, the journeymen's dormitory and the master's rooms over the shop."""
    b = Building("smithy_grand", 12, 11)
    b.header = [
        "The grand smithy: the smith and ironmonger. A shop front of rough stone with dressed stone piers, two broad",
        "display windows with an anvil and lamps in each under a plank canopy, steps and lamps at the door; brick above",
        "with stone quoins and string course; a hipped roof with three gables over the front and the two forge stacks",
        "through it. Ground floor, front: the shop, its counter (twelve casks with room for their tags, the work on",
        "them) and the stock behind (chests, casks two high). Behind it, through a broad arch, the forge hall two",
        "storeys high: two brick forges with an oven at each corner and a stack each, five anvils round them, four",
        "grindstones, the quench (four cauldrons), the benches, the tool chests, the coal casks two high and the yard",
        "door. Over the shop: the master's office (desk, books, the strong chest), the journeymen's dormitory (six",
        "beds, two chests) and the master's room (bed, table, chest).",
        "Footprint: 21 wide x 21 deep on the ground (walls 21 x 19, the steps and the lamps before and behind), 23 x 21",
        "with the eaves; two storeys under a hall two storeys high, the roof and the stacks, 21 layers.",
        "Needs: rough and dressed stone and brick in quantity, logs and planks, glass, iron (the anvils).",
    ]
    b.footing(-11, 11, -9, 9)
    for x in range(-1, 2):
        b.set(x, -1, -10, "k")
    for x in (-3, 3):
        b.set(x, 0, -10, "P")
        b.set(x, 1, -10, "l")
    b.set(2, 0, 10, "P")                                          # a lamp at the yard door
    b.set(2, 1, 10, "l")
    for x in list(range(-10, -5)) + list(range(6, 11)):
        b.set(x, 4, -10, "=")
    # ---- the ground storey: rough stone, dressed stone piers and quoins
    G = {"S": "SSSS", "w": "wwww", "g": "wGGw", "G": "wGGG", "d": "D.GS", "8": "8.ww"}
    b.run_x(-9, -11, 0, sym("SGGGGSwgwSS", "d"), G)
    b.run_x(9, -11, 0, sym("SwgwgwgwgwS", "8"), G)
    b.run_z(-11, -8, 0, "gwgwgwSwgwgwgwgww", G)                  # z -8..8
    b.run_z(11, -8, 0, "gwgwgwSwgwgwgwgww", G)
    # ---- the hall's walls go on up past the shop's floor: a stone course, then brick and tall windows
    for z in range(-1, 10):
        b.set(-11, 4, z, "S")
        b.set(11, 4, z, "S")
    for x in range(-11, 12):
        b.set(x, 4, 9, "S")
    U = {"Q": "SSSS", "Z": "ZZZZ", "g": "ZGGZ", "t": "GGGZ"}
    b.run_x(-9, -11, 5, sym("QZgZgZgZZgZ", "g"), U)
    b.run_x(9, -11, 5, "Q" + "Zt" * 10 + "ZQ", U)
    for x in (-11, 11):
        b.run_z(x, -8, 5, "gZgZgZQ" + "ZtZtZZtZtZ", U)          # z -8..8
    # ---- the ground floor: the shop at the front, the forge hall behind the arch
    b.plan(0, "\n".join([
        "?QQ.CC.TT.....TT.CC.QQ?",                                # z 8: the coal, the tool chests, the benches
        "?.....................?",
        "?" + "." * 8 + "V...V" + "." * 8 + "?",
        "?.....................?",
        "?&.........a.........&?",                                # z 4: the forges go in here
        "?&...................&?",
        "?.....................?",
        "?..a..a.........a..a..?",                                # z 1: anvils at the ovens' mouths
        "?V...................V?",
        "?.....................?",
        "?" + "S" * 9 + "..." + "S" * 9 + "?",                    # z -2: the wall between, its arch
        "??.QCCQ.........QCCQ.Q?",                                # z -3: the stock
        "??" + "." * 20 + "?",
        "??QQQQQQQ.....QQQQQQQ.?",                                # z -5: the counter
        "??" + "." * 20 + "?",
        "??" + "." * 20 + "?",
        "?.la...............al.?",                                # z -8: the windows' show
    ]), x0=-11, z1=8)
    forge(b, -8, 3, 19)
    forge(b, 5, 3, 19)
    for x in (-10, -9, 9, 10):
        b.set(x, 1, 8, "Q")
    for x in (-8, -5, 5, 8, 10):
        b.set(x, 1, -3, "Q")
    for y in range(1, 9):
        for x in range(-10, 11):
            if y >= 3 or abs(x) >= 2:
                b.set(x, y, -2, "S")
    for z in (0, 7):                                              # tie beams across the hall, lamps under them
        for x in range(-10, 11):
            b.set(x, 7, z, "-")
    for x in range(-5, 6):                                        # two between the stacks
        b.set(x, 7, 3, "-")
        b.set(x, 7, 5, "-")
    for z in (1, 2, 4, 6):                                        # and a beam down the middle joining them
        b.set(0, 7, z, "|")
    for x in (-8, -5, 5, 8):                                      # lamps on the forges' shoulders
        b.set(x, 4, 3, "l")
        b.set(x, 4, 4, "l")
    holes = stair(b, -10, -7, 0, "B", 5, rail=False)
    b.floor(4, -11, 11, -9, -2, corner="S", along_x="S", along_z="S", holes=set(holes))
    b.floor(9, -11, 11, -9, 9, corner="S", along_x="S", along_z="S")
    # ---- over the shop: the office, the dormitory, the master's room
    for y in range(5, 9):
        for z in range(-8, -2):
            for x in (-4, 4):
                if not (z == -7 and y in (5, 6)):
                    b.set(x, y, z, "W")
    b.set(-4, 5, -7, "Y")
    b.set(4, 5, -7, "Y")
    b.plan(5, """
        ?.KKC.
        ?.....
        ?.....
        ?.....
        ?..r..
        ?.....
    """, x0=-10, z1=-3)
    b.plan(5, """
        .[...].
        ).....(
        .[...].
        .......
        .......
        .[...].
    """, x0=-3, z1=-3)
    b.plan(5, """
        ....].
        ......
        .<P>.(
        ......
        ......
        ).....
    """, x0=5, z1=-3)
    for (x, y, z), c in list(b.g.items()):
        if c == "P" and y == 5 and b.get(x, y + 1, z) == ".":
            b.set(x, y + 1, z, "X")
    # ---- brought in to twenty-one across on the ground: a bay out of each side of the forges and the shop
    b.squeeze(drop_x=(-7, 7))
    b.run_x(-9, -10, 5, sym("QZgZgZgZZg", "g"), U)
    b.set(-6, 5, -7, "r")                                         # the master's desk, over the shop door's side
    for x, c in ((5, "<"), (6, "P"), (7, ">"), (8, ".")):
        b.set(x, 5, -5, c)
    b.set(6, 6, -5, "X")
    # ---- the roof: hipped, three gables over the front, the stacks through it
    b.roof([("hip", -10, 10, -9, 9, 9, 1), ("z", -8, -4, -9, -7, 9, 1), ("z", -2, 2, -9, -7, 9, 1),
            ("z", 4, 8, -9, -7, 9, 1)], wall="Z",
           windows={(-6, 10, -9), (0, 10, -9), (6, 10, -9), (0, 11, -9)})
    b.chimney(-6, -6, 3, 4, 4, 19)
    b.chimney(6, 6, 3, 4, 4, 19)
    guard_holes(b, keep={(-8, 5, -3)})
    auto_lamps(b, limit=80)
    return b


# ============================================================================ the workshop

@design
def workshop_large():
    """A brick workroom with a timber-framed weaving floor jettied out over the street under a gable to the front."""
    b = Building("workshop_large", 8, 8)
    b.header = [
        "The large workshop: a brick workroom with stone quoins, a broad shop window and the door to the street, a",
        "timber-framed upper floor jettied out over the front on carved brackets, its gable to the street with the loft",
        "window in it, lamps at the door.",
        "Ground floor: the counter (six casks with room for their tags), the joiners' benches and the grindstone, the",
        "kilns (two furnaces), the dye vats (two cauldrons), the stores (casks two high, a chest), the back door to the",
        "yard. Up the stair: the weaving floor, four looms under the front windows, the cutting benches and the cloth",
        "store (chests, casks) along the back.",
        "Footprint: 15 wide x 16 deep (walls 13 x 13, the jetty a place out over the front, eaves round); two storeys",
        "and the roof, 18 layers.",
        "Needs: brick and dressed stone, logs and planks, glass.",
    ]
    b.footing(-6, 6, -6, 6)
    G = {"S": "SSSS", "Z": "ZZZZ", "G": "ZGGG", "g": "ZGGZ", "d": "D.GZ", "8": "8.ZZ"}
    b.run_x(-6, -6, 0, sym("SGGGZZ", "d"), G)
    b.run_x(6, -6, 0, sym("SgZgZZ", "8"), G)
    b.run_z(-6, -5, 0, "ZgZgZZZgZgZ", G)                          # z -5..5
    b.run_z(6, -5, 0, "ZgZgZZZgZgZ", G)
    for x in (-6, -2, 2, 6):                                      # the jetty's brackets
        b.set(x, 3, -7, "n")
    b.plan(0, """
        TT.U...U.&&
        ...........
        ?.........C
        ?..TT.V....
        ?........QQ
        ?........QQ
        ?..........
        ...........
        .QQQ...QQQ.
        ...........
        ...........
    """, x0=-5, z1=5)
    for x in (4, 5):
        for z in (0, 1):
            b.set(x, 1, z, "Q")
    holes = stair(b, -5, -1, 0, "B", 5, rail=False)
    b.floor(4, -6, 6, -7, 6, holes=set(holes))
    U = {"L": "LLLL", "W": "WWWW", "g": "WGGW"}
    b.run_x(-7, -6, 5, sym("LggLgg", "L"), U)
    b.run_x(6, -6, 5, sym("LgWLWg", "L"), U)
    b.run_z(-6, -6, 5, "gWgLWgWLgWgWL", U)                        # z -6..6
    b.run_z(6, -6, 5, "gWgLWgWLgWgWL", U)
    b.set(-6, 5, -7, "L"); b.set(6, 5, -7, "L")
    for y in (6, 7, 8):
        b.set(-6, y, -7, "L"); b.set(6, y, -7, "L")
    b.plan(5, """
        ..CC.QQ.CC.
        ...........
        ?..........
        ?.T.....T..
        ?..........
        ?..........
        ...........
        .N.N...N.N.
        ...........
        ...........
        ...........
        ...........
    """, x0=-5, z1=5)
    b.floor(9, -6, 6, -7, 6)
    b.roof([("z", -6, 6, -7, 6, 9, 1)], wall="W",
           windows={(0, 10, -7), (0, 11, -7), (0, 12, -7), (-2, 10, -7), (2, 10, -7)})
    b.set(-3, -1, 7, "F"); b.set(-2, -1, 7, "F")                  # the kilns' stack, up the back wall
    b.chimney(-3, -2, 7, 7, 0, 17)
    guard_holes(b, keep={(-5, 5, 4)})
    auto_lamps(b)
    return b


@design
def workshop_grand():
    """The workshops round a yard: the showroom and the weaving floor in the front range, the joinery and the
    apprentices' dormitory down one side, the kilns and dye house and the master's rooms down the other, the yard
    walled across the back with its gate."""
    b = Building("workshop_grand", 12, 11)
    b.header = [
        "The grand workshop: three ranges round a paved yard, brick below with stone quoins, timber-framed above, each",
        "range under its own gabled roof, the yard closed across the back by a wall with a gate under a lintel and a",
        "lamp on each pier; the kilns' stack through the east range's roof; lamps at every door.",
        "Front range: the showroom (twelve counters with room for their tags, the stair, the door through to the",
        "yard) and over it the weaving floor (six looms under the front windows, the cutting benches, the cloth chests).",
        "West range: the joinery (four benches, the grindstone, chests, casks) and over it the apprentices' dormitory",
        "(five beds, a chest by each). East range: the kilns (three furnaces) and the dye vats (three cauldrons), and",
        "over them the master's rooms (two beds, the desk, books, chests). In the yard: two benches, hay, casks, a grindstone.",
        "Footprint: 21 wide x 20 deep on the ground (walls 21 x 19, the steps), 23 x 21 with the eaves; two storeys and",
        "the roofs, 16 layers.",
        "Needs: brick and dressed stone, logs and planks in quantity, glass.",
    ]
    b.footing(-11, 11, -9, -3)
    b.footing(-11, -7, -2, 9)
    b.footing(7, 11, -2, 9)
    b.fill(-6, 6, -1, -1, -2, 9, "F")                              # the yard, paved
    for x in range(-1, 2):
        b.set(x, -1, -10, "k")
    # ---- the walls: brick below, timber above
    G = {"S": "SSSS", "Z": "ZZZZ", "g": "ZGGZ", "G": "ZGGG", "d": "D.GZ", "8": "8.ZZ", "7": "7.ZZ", "Y": "Y.ZZ"}
    U = {"L": "LLLL", "W": "WWWW", "g": "WGGW", "8": "8.WW"}
    b.run_x(-9, -11, 0, sym("SGGGZgZgZZZ", "d"), G)
    b.run_x(-9, -11, 5, sym("LggLggLgLgL", "g"), U)
    b.run_x(-3, -10, 0, "ZZZS" + "ZgZgZZ8ZZgZgZ" + "SZZZ", G)
    b.run_x(-3, -10, 5, "W8WL" + "WgWgLgLgLgWgW" + "LW8W", U)
    b.run_z(-7, -2, 0, "ZgZgZ7ZgZgZ", G)                          # the yard sides, z -2..8
    b.run_z(7, -2, 0, "ZgZgZYZgZgZ", G)
    b.run_z(-7, -2, 5, "WgWgLWLgWgW", U)
    b.run_z(7, -2, 5, "WgWgLWLgWgW", U)
    b.run_z(-11, -8, 0, "gZgZgSZgZgZZZgZgZ", G)                  # the outer sides, z -8..8
    b.run_z(11, -8, 0, "gZgZgSZgZgZZZgZgZ", G)
    b.run_z(-11, -8, 5, "gWgWgLWgWgWgWgWgW", U)
    b.run_z(11, -8, 5, "gWgWgLWgWgWgWgWWW", U)
    for x0 in (-11, 7):                                           # the ranges' back ends
        b.run_x(9, x0, 0, "SZgZS", G)
        b.run_x(9, x0, 5, "LWgWL", U)
    # ---- the yard wall, its gate under a lintel, a lamp on each pier
    for x in range(-6, 7):
        if abs(x) <= 1:
            b.set(x, 0, 9, "g"); b.set(x, 2, 9, "S")
        elif abs(x) == 2:
            for y in (0, 1, 2):
                b.set(x, y, 9, "S")
            b.set(x, 3, 9, "l")
        else:
            b.set(x, 0, 9, "w"); b.set(x, 1, 9, "w"); b.set(x, 2, 9, "s")
    # ---- the ground floors
    b.plan(0, "\n".join([
        "?.QCCQ.........QCCQ.Q",                                   # z -4: the showroom's stock
        "?" + "." * 20,
        "?QQQQQQQ.....QQQQQQQ.",                                   # z -6: the counter
        "?" + "." * 20,
        "." * 21,
    ]), x0=-10, z1=-4)
    b.plan(0, """
        C.C
        ...
        T..
        T..
        ...
        ...
        ...
        V..
        T..
        T..
        Q.Q
    """, x0=-10, z1=8)
    b.plan(0, """
        C.&
        ..&
        ..&
        ...
        ..2
        ...
        ..2
        ...
        ..2
        ...
        Q.Q
    """, x0=8, z1=8)
    for x in (-8, -5, 5, 8, 10):
        b.set(x, 1, -4, "Q")
    for p in ((-6, 0, 8), (-5, 0, 8), (-6, 0, 7), (-6, 1, 8), (6, 0, 8), (5, 0, 8), (6, 1, 8)):
        b.set(*p, "y" if p[0] < 0 else "Q")
    b.set(4, 0, 7, "V")
    for x in range(-6, 7):                                        # a pentice round the yard, lamps under it
        b.set(x, 4, -2, "v")
    for z in range(-1, 9):
        b.set(-6, 4, z, "<")
        b.set(6, 4, z, ">")
    holes = stair(b, -10, -8, 0, "B", 5, rail=False)
    b.floor(4, -11, 11, -9, -3, holes=set(holes))
    b.floor(4, -11, -7, -3, 9)
    b.floor(4, 7, 11, -3, 9)
    # ---- the upper floors
    b.plan(5, "\n".join([
        "?..CC.T.......T.CC...",                                   # z -4
        "?" + "." * 20,
        "?.N.N.N.......N.N.N..",                                   # z -6: the looms
        "?" + "." * 20,
        "." * 21,
    ]), x0=-10, z1=-4)
    b.plan(5, """
        .[.
        )..
        .[.
        )..
        .[.
        )..
        .[.
        )..
        .[.
        ...
        ...
    """, x0=-10, z1=8)
    b.plan(5, """
        KK.
        .].
        ..(
        ...
        .].
        ..(
        ...
        .r.
        ...
        ..C
        ...
    """, x0=8, z1=8)
    b.floor(9, -11, 11, -9, -3)
    b.floor(9, -11, -7, -3, 9)
    b.floor(9, 7, 11, -3, 9)
    b.squeeze(drop_x=(-5, 5))                                      # twenty-one across on the ground
    b.set(-2, 0, 5, "T"); b.set(2, 0, 5, "T")                      # benches out in the yard
    b.roof([("x", -10, 10, -9, -3, 9, 1), ("z", -10, -6, -3, 9, 9, 1), ("z", 6, 10, -3, 9, 9, 1)], wall="W",
           windows={(0, 10, -9), (0, 11, -9), (-8, 10, 9), (8, 10, 9)})
    b.chimney(9, 9, 1, 1, 0, 14)
    guard_holes(b, keep={(-9, 5, -3)})
    auto_lamps(b, limit=80)
    return b


# ============================================================================ the store

def stepped_gable(b, z, x0, x1, eaves, steps, cap="s", wall="Z"):
    """A stepped gable wall at z over x0..x1 from the eaves up, standing proud of the roof behind it: `steps` is
    [(half-width from the middle, top layer)...] outward in; each step's top capped with a slab."""
    mid = (x0 + x1) // 2
    for x in range(x0, x1 + 1):
        d = abs(x - mid)
        top = max(t for w, t in steps if d <= w)
        for y in range(eaves, top + 1):
            b.set(x, y, z, wall)
        b.set(x, top + 1, z, cap)


@design
def store_large():
    """The emporium: a stone shop front with its stepped brick gable to the street, the sales floor, the stockroom
    and the crafters' room behind, the office and the second workroom and the overflow store upstairs."""
    b = Building("store_large", 8, 8)
    b.header = [
        "The large store: the town's emporium. A front of dressed stone with broad display windows wrapping round the",
        "corners under a plank canopy, the brick storey over it with stone quoins and a stone string course, and its",
        "gable to the street stepped up to a peak with a stone slab on every step; the roof behind it pitched from front",
        "to back; the stack from the furnace up the back wall; steps and lamp posts at the door.",
        "Ground floor: the sales floor (two counters across it and one down the side, casks in the windows, every one",
        "with room for its frame and price tag; shelves of casks and chests along the back of it); through the",
        "partition the stockroom (chests, casks two high) and the crafters' room (two benches, the loom, the furnace, the",
        "grindstone, the anvil, a cask for the finished work), the back door. Upstairs: the stock keeper's office (desk,",
        "books, chest), the second workroom (three benches, a loom) and the overflow store (chests, casks two high).",
        "Footprint: 15 wide x 16 deep on the ground (walls 15 x 15, the steps and lamps), 17 x 17 with the eaves; two",
        "storeys and the roof, 21 layers.",
        "Needs: dressed stone and brick, glass, logs and planks.",
    ]
    b.footing(-7, 7, -7, 7)
    for x in (-1, 0, 1):
        b.set(x, -1, -8, "k")
    for x in (-2, 2):
        b.set(x, 0, -8, "P"); b.set(x, 1, -8, "l")
    for x in list(range(-6, -2)) + list(range(3, 7)):
        b.set(x, 4, -8, "=")
    G = {"S": "SSSS", "G": "SGGG", "g": "SGGS", "d": "D.GS", "8": "8.SS"}
    b.run_x(-7, -7, 0, sym("SGGGGSS", "d"), G)
    b.run_x(7, -7, 0, "SgSgSg8SSgSgSgS", G)
    b.run_z(-7, -6, 0, "GGSgSgSSgSgSS", G)                        # z -6..6
    b.run_z(7, -6, 0, "GGSgSgSSgSgSS", G)
    b.plan(0, """
        ?CCCCC.W.TTNUV
        ?.....(W......
        ?Q....(W.....a
        ?Q....(W......
        ?Q.....W.....Q
        ?WWW.WWWWW.WWW
        ?WCQ.QCQCQ.QCQ
        ?.............
        ??QQQQQ.QQQQQ.
        ??...........Q
        ??...........Q
        ??...........Q
        ?..QQ.....QQ..
    """, x0=-7, z1=6)
    for x in (-6, -4, -2, 0, 2, 4, 6):
        if b.get(x, 0, 0) == "Q":
            b.set(x, 1, 0, "Q")
    for z in (2, 3, 4):
        b.set(-6, 1, z, "Q")
    for y in (1, 2, 3):
        for x in range(-6, 7):
            if x not in (-3, 3) or y > 1:
                b.set(x, y, 1, "W")
        for z in range(2, 7):
            b.set(0, y, z, "W")
    for z in range(2, 7):
        b.set(0, 0, z, "W")
    for y in (1, 2, 3):
        b.set(-6, y, 0, "W")
    holes = stair(b, -6, -5, 0, "B", 5, rail=False)
    b.floor(4, -7, 7, -7, 7, corner="S", along_x="S", along_z="S", holes=set(holes))
    U = {"Q": "SSSS", "Z": "ZZZZ", "g": "ZGGZ"}
    b.run_x(-7, -7, 5, sym("QZggZgZ", "Z"), U)
    b.run_x(7, -7, 5, sym("QZgZgZZ", "Z"), U)
    b.run_z(-7, -6, 5, "gZgZgZZZgZgZg", U)
    b.run_z(7, -6, 5, "gZgZgZZZgZgZg", U)
    b.plan(5, """
        ?CC.QQ.CC.QQ.C
        ?.............
        ?).........(..
        ?)............
        ?.............
        ?WWWWWW.WWWWWW
        ?........TT.N.
        ??.....W......
        ??.....W.....T
        ??....(W......
        ??..r..W.....T
        ?......W......
        ?....KKW......
    """, x0=-7, z1=6)
    for x in (-3, -2, 3, 4):
        b.set(x, 6, 6, "Q")
    for y in (6, 7, 8):
        for x in range(-6, 7):
            if x != 0 or y > 6:
                b.set(x, y, 1, "W")
        for z in range(-6, 0):
            b.set(0, y, z, "W")
    b.floor(9, -7, 7, -7, 7, corner="S", along_x="S", along_z="S")
    b.roof([("z", -7, 7, -7, 7, 9, 1)], wall="Z", open_cells={(x, -8) for x in range(-8, 9)},
           windows={(0, 10, 7), (0, 11, 7), (0, 12, 7)})
    stepped_gable(b, -7, -7, 7, 9, [(7, 11), (5, 13), (3, 15), (1, 17)])
    for y in (10, 11, 12, 13):                                    # the gable's windows, a stone band across it
        b.set(0, y, -7, "G")
    for x in range(-5, 6):
        if b.get(x, 14, -7) == "Z":
            b.set(x, 14, -7, "S")
    b.set(5, -1, 8, "F")
    b.chimney(5, 5, 8, 8, 0, 15)                                  # the furnace's stack up the back wall
    guard_holes(b, keep={(-6, 5, 0)})
    auto_lamps(b)
    return b


def inner(*rows, width=19):
    """Rows of a floor's inside (each `width` across), walled by '?' either side for plan(): checked for width."""
    for r in rows:
        if len(r) != width:
            raise ValueError("a row %d across, not %d: %r" % (len(r), width, r))
    return "\n".join("?" + r + "?" for r in rows)


@design
def store_grand():
    """The great emporium: three storeys of stone and brick behind a stepped gable with the hoist beam at its peak;
    the sales floor and the goods-in, the workrooms and the cloth room, the warehouse and the office."""
    b = Building("store_grand", 12, 11)
    b.header = [
        "The grand store: the emporium. Three storeys: a front of dressed stone and plate glass under a plank canopy,",
        "steps and lamp posts at the door; two storeys of brick over it with stone quoins and stone string courses; and",
        "a great stepped gable to the street (and another behind), a slab on every step, its peak carrying the hoist",
        "beam with a lamp hung from it, a column of windows under it. The roof between the gables, the furnace's stack",
        "up the back wall.",
        "Ground floor: the sales floor (two long counters across it, a short one down each side, casks in the windows,",
        "all with room for their frames and tags; shelves of casks and chests along the back of it), and through the",
        "partition the goods-in (racks of casks two high, the wall of chests, the packing bench, the back door). The",
        "stair climbs in the back corner, one flight over the other. First floor: the workrooms (six benches, three",
        "looms, the grindstone, the anvil, the furnace, the benches' chests) and the cloth room at the front (two",
        "counters, chests). Second floor: the warehouse (racks of casks two high, a wall of chests) and, through its",
        "partition, the stock keeper's office (desk, books, chests, the packing benches, the manager's table).",
        "Footprint: 21 wide x 21 deep on the ground (walls 21 x 19, the steps, lamp posts and the stack), 23 x 21 with",
        "the eaves; three storeys under the gables, 28 layers.",
        "Needs: dressed stone and brick in quantity, glass, logs and planks.",
    ]
    b.footing(-10, 10, -9, 9)
    for x in (-1, 0, 1):
        b.set(x, -1, -10, "k")
    for x in (-3, 3):
        b.set(x, 0, -10, "P"); b.set(x, 1, -10, "l")
    for x in list(range(-9, -1)) + list(range(2, 10)):
        b.set(x, 4, -10, "=")
    G = {"S": "SSSS", "G": "SGGG", "g": "SGGS", "d": "D.GS", "8": "8.SS"}
    b.run_x(-9, -10, 0, sym("SGGGGSGGGS", "d"), G)
    b.run_x(9, -10, 0, sym("SgSgSgSgSS", "8"), G)
    for x in (-10, 10):
        b.run_z(x, -8, 0, "GGGSgSgSgSSgSgSgS", G)                 # z -8..8
    U = {"Q": "SSSS", "Z": "ZZZZ", "g": "ZGGZ"}
    for y0 in (5, 10):
        b.run_x(-9, -10, y0, sym("QZggZggZZZ", "g"), U)
        b.run_x(9, -10, y0, sym("QZgZgZgZgZ", "Z"), U)
        for x in (-10, 10):
            b.run_z(x, -8, y0, "gZgZgZgZgZgZgZgZg", U)
    # ---- the ground floor
    b.plan(0, inner(
        "CCCCCCCC...CCCCC.QW",                                    # z 8: the goods-in's wall of chests
        "...................",
        ".QQQQQ...QQQQQ.....",
        "...................",
        ".QQQQQ...QQQQQ..T..",
        "...................",
        "WWWW.WWWWWWW.WWWW..",                                    # z 2: the partition
        "QCQC.QCQCQCQ.CQCQ..",                                    # z 1: the shelves
        "...................",
        "...................",
        ".QQQQQQQ...QQQQQQQ.",                                    # z -2: the back counter
        "...................",
        "...................",
        ".QQQQQQQ...QQQQQQQ.",                                    # z -5: the front counter
        "Q.................Q",
        "Q.................Q",
        "..QQ...........QQ..",                                    # z -8: the windows' show
    ), x0=-10, z1=8)
    for (x, y, z), c in list(b.g.items()):
        if c == "Q" and y == 0 and z in (1, 4, 6, 8):
            b.set(x, 1, z, "Q")
    for y in (1, 2, 3):
        b.set(9, y, 8, "W")
    for y in (1, 2, 3):
        for x in range(-9, 8):
            if not (x in (-5, 3) and y == 1):
                b.set(x, y, 2, "W")
    # ---- the first floor: the workrooms, the cloth room
    b.plan(5, inner(
        "CCQQCC.TTT.CQQC....",
        "...................",
        ".N.N.N....T.T.T....",
        "...................",
        "...................",
        "V.a.U..............",
        "...................",
        "...................",
        "...................",
        "...................",
        ".QQQQQ.......QQQQQ.",
        "...................",
        "...................",
        ".QQQQQ.......QQQQQ.",
        "...................",
        "C.C.C.........C.C.C",
        "...................",
    ), x0=-10, z1=8)
    for x in (-7, -6, 3, 4):
        b.set(x, 6, 8, "Q")
    # ---- the second floor: the warehouse, the office
    b.plan(10, inner(
        "CCCCCCC.CCCCCC.....",
        "...................",
        ".QQQQ.QQQQ.QQQQ....",
        "...................",
        ".QQQQ.QQQQ.QQQQ....",
        "...................",
        "...................",
        "WWWWWWW.WWWWWWWWWWW",                                    # z 1: the office's wall
        ".KKKK....r.....TT..",
        "...................",
        ")" + "." * 17 + "(",
        "...................",
        "........<P>........",
        "...................",
        "...................",
        "...................",
        "...................",
    ), x0=-10, z1=8)
    for (x, y, z), c in list(b.g.items()):
        if c == "Q" and y == 10 and z in (4, 6):
            b.set(x, 11, z, "Q")
    for y in (11, 12, 13):
        for x in range(-9, 10):
            if not (x == -2 and y == 11):
                b.set(x, y, 1, "W")
    b.set(0, 11, -4, "X")
    # ---- the stair: up the back corner, one flight over the other
    h4 = stair(b, 9, 3, 0, "B", 5, rail=False)
    h9 = stair(b, 8, 7, 5, "F", 5, rail=False)
    for y, holes in ((4, h4), (9, h9), (14, ())):
        b.floor(y, -10, 10, -9, 9, corner="S", along_x="S", along_z="S", holes=set(holes))
    # ---- the roof between the stepped gables; the hoist beam; the stack
    b.roof([("z", -10, 10, -9, 9, 14, 1)], wall="Z", open_cells={(x, z) for x in range(-11, 12) for z in (-10, 10)})
    steps = [(10, 16), (8, 18), (6, 21), (4, 23), (2, 25)]
    stepped_gable(b, -9, -10, 10, 14, steps)
    stepped_gable(b, 9, -10, 10, 14, steps)
    for y in range(15, 24):
        b.set(0, y, -9, "S" if y in (19,) else "G")
        b.set(0, y, 9, "S" if y in (19,) else "G")
    for x in (-4, 4):
        for y in (15, 16, 17):
            b.set(x, y, -9, "G")
    for x in range(-10, 11):                                      # a stone course across the gable
        b.set(x, 14, -9, "S")
        b.set(x, 14, 9, "S")
    b.set(0, 24, -10, "|")                                        # the hoist beam, a lamp hung from it
    b.set(0, 23, -10, "j")
    for x in (-6, -5):
        b.set(x, -1, 10, "F")
    b.chimney(-6, -5, 10, 10, 0, 22)
    guard_holes(b, keep={(9, 5, 8), (8, 10, 2)})
    auto_lamps(b, limit=120)
    return b


# ============================================================================ the bank

@design
def bank_large():
    """A stone bank under a pediment on four columns: the banking hall, its counter and the clerks' desks, the vault;
    the manager's office, the clerks' room and the board room upstairs."""
    b = Building("bank_large", 8, 8)
    b.header = [
        "The large bank: a house of business in stone. Rough-dressed stone below, smooth above, tall windows; a portico",
        "of four columns two storeys high before the door under a stone pediment, the roof running back from it; steps",
        "up to the portico, lamps standing either side of the door.",
        "Ground floor: the banking hall (the counter of six casks across it with the way through in the middle, three",
        "clerks' desks behind it, the ledger's lectern before the counter's end for anybody to read) and, behind a wall",
        "of dressed stone and its door, the vault (strongboxes round three walls). The stair up the right wall to the",
        "manager's office (desk, books, chests), the clerks' room (two desks, chests) and the board room (a table, six",
        "chairs).",
        "Footprint: 13 wide x 15 deep on the ground (walls 13 x 12, the portico and steps), 15 x 16 with the eaves; two",
        "storeys and the roof, 18 layers.",
        "Needs: rough and dressed stone in quantity, glass, logs and planks.",
    ]
    b.footing(-6, 6, -7, 6)
    for x in range(-3, 4):
        b.set(x, -1, -8, "k")
    for x in (-5, -2, 2, 5):                                      # the columns
        for y in range(0, 9):
            b.set(x, y, -7, "S")
    b.set(-1, 0, -6, "l"); b.set(1, 0, -6, "l")
    G = {"w": "wwww", "g": "wGGw", "d": "D.Gw", "8": "8.ww", "S": "SSSS"}
    b.run_x(-5, -6, 0, sym("wgwgww", "d"), G)
    b.run_x(6, -6, 0, sym("wgwgww", "w"), G)
    b.run_z(-6, -4, 0, "gwgwwSwgwg", G)                           # z -4..5
    b.run_z(6, -4, 0, "gwgwwSwgwg", G)
    b.plan(0, inner(
        "CCCCCCCCCCC",                                            # z 5: the vault's strongboxes
        "...........",
        ")........(.",
        "SSSSS8SSSSS",                                            # z 2: the vault's wall
        ".r..r..r...",
        "...........",
        ".QQQ...QQQ.",                                            # z -1: the counter
        "...........",
        "....5......",
        "...........",
        width=11), x0=-6, z1=5)
    for y in (1, 2, 3):
        for x in range(-5, 6):
            if not (x == 0 and y == 1):
                b.set(x, y, 2, "S")
    holes = stair(b, 5, -3, 0, "B", 5, rail=False)
    b.floor(4, -6, 6, -7, 6, corner="S", along_x="S", along_z="S", holes=set(holes))
    for x in range(-6, 7):                                        # the portico's ceiling stays open to the columns
        b.set(x, 4, -7, "." if x not in (-6, 6) else "S")
        b.set(x, 4, -6, "." if x not in (-6, 6) else "S")
    U = {"S": "SSSS", "g": "SGGS"}
    b.run_x(-5, -6, 5, sym("SgSgSS", "g"), U)
    b.run_x(6, -6, 5, sym("SgSgSS", "S"), U)
    b.run_z(-6, -4, 5, "gSgSSSgSgS", U)
    b.run_z(6, -4, 5, "gSgSSSgSgS", U)
    b.plan(5, inner(
        "KKK.W.<P>..",
        "....W......",
        ".r..W.<P>..",
        "....Y......",
        "WWWWW.<P>..",
        "...........",
        ".r..r......",
        "...........",
        "C..........",
        "...........",
        width=11), x0=-6, z1=5)
    for y in (6, 7, 8):
        for z in range(2, 6):
            if not (z == 2 and y == 6):
                b.set(-1, y, z, "W")
        for x in range(-5, 0):
            b.set(x, y, 1, "W")
    for (x, y, z), c in list(b.g.items()):
        if c == "P" and y == 5 and b.get(x, y + 1, z) == ".":
            b.set(x, y + 1, z, "X")
    b.floor(9, -6, 6, -7, 6, corner="S", along_x="S", along_z="S")
    b.roof([("z", -6, 6, -7, 6, 9, 1)], wall="S", windows={(0, 11, -7), (0, 12, -7)})
    b.chimney(-4, -3, 6, 6, 9, 15)
    guard_holes(b, keep={(5, 5, 2)})
    auto_lamps(b)
    return b


@design
def bank_grand():
    """The great bank: three storeys of stone behind a portico of six columns as high as the building under its
    pediment; the banking hall and the vault, the clerks' hall, the directors' floor."""
    b = Building("bank_grand", 12, 11)
    b.header = [
        "The grand bank: three storeys of stone, rough-dressed at the ground, smooth above, string courses at each",
        "floor; a portico of six columns three storeys high across the front under a stone pediment with a window in",
        "it, the hipped roof behind with two stacks; broad steps up to the portico, lamps standing at the door.",
        "Ground floor: the banking hall (two counters of casks across it with the way through the middle, five clerks'",
        "desks behind them, the ledger's lectern for anybody to read) and, behind a wall of dressed stone and its door,",
        "the vault (strongboxes round its walls, two high). The stair climbs in the back corner, one flight over the",
        "other. First floor: the clerks' hall (six desks, the ledger chests along the walls). Second floor: the board",
        "room (a long table, chairs down both sides), the manager's office (desk, books, the strong chest), the",
        "directors' rooms (desks, chests).",
        "Footprint: 21 wide x 21 deep on the ground (walls 21 x 17, the portico and steps three deep in front), 23 x 22",
        "with the eaves; three storeys and the roof, 24 layers.",
        "Needs: rough and dressed stone in quantity, glass, logs and planks.",
    ]
    b.footing(-10, 10, -10, 9)
    for x in (-1, 0, 1):
        b.set(x, -1, -10, "k")
    for x in (-7, -4, -2, 2, 4, 7):                               # the columns, the height of the building
        for y in range(0, 14):
            b.set(x, y, -10, "S")
    b.set(-1, 0, -8, "l"); b.set(1, 0, -8, "l")
    G = {"w": "wwww", "g": "wGGw", "d": "D.Gw", "8": "8.ww", "S": "SSSS"}
    b.run_x(-7, -10, 0, sym("wgwgwgwgww", "d"), G)
    b.run_x(9, -10, 0, sym("wgwgwgwgww", "8"), G)
    for x in (-10, 10):
        b.run_z(x, -6, 0, "gwgwgwwwgwgwgww", G)                   # z -6..8
    b.plan(0, inner(
        "CCCCCCCCC.CCCCCC..W",                                    # z 8: the vault's back wall of strongboxes
        "..................W",
        ")..............(...",
        ")..............(...",
        "SSSSSSSSS8SSSSSS...",                                    # z 4: the vault's wall
        "...................",
        ".r..r..r..r..r.....",                                    # z 2: the clerks' desks
        "...................",
        ".QQQQQQQ...QQQQQQQ.",                                    # z 0: the counter
        "...................",
        "...................",
        "...5...............",
        "...................",
        "...................",
        "...................",
    ), x0=-10, z1=8)
    for y in (1, 2, 3):
        for x in range(-9, 7):
            if not (x == 0 and y == 1):
                b.set(x, y, 4, "S")
        for z in range(5, 9):
            b.set(7, y, z, "S")
    for z in range(5, 9):
        b.set(7, 0, z, "S")
    for y in (1, 2, 3):
        b.set(9, y, 8, "W")
    # ---- the first floor: the clerks' hall
    b.plan(5, inner(
        "CCCCC.CCCCC.CCCC...",
        "...................",
        "...................",
        ".r..r..r..r..r..r..",
        "...................",
        "...................",
        "...................",
        ")" + "." * 17 + "(",
        ")" + "." * 17 + "(",
        "...................",
        "...................",
        "...................",
        "...................",
        "...................",
        "...................",
    ), x0=-10, z1=8)
    # ---- the second floor: the board room, the office, the directors' rooms
    b.plan(10, inner(
        "KKK.r.W.r..W.r.C...",
        "......W....W.......",
        ").....W....W.......",
        "WWW8WWWWW8WWWW8WW..",                                    # z 5: the rooms' wall
        "...................",
        "...................",
        "....<P><P><P><P>...",                                    # z 2: the board table
        "...................",
        "....<P><P><P><P>...",
        "...................",
        "...................",
        "...................",
        "...................",
        "...................",
        "...................",
    ), x0=-10, z1=8)
    for y in (11, 12, 13):
        for x in range(-9, 8):
            if not (x in (-6, 0, 5) and y == 11):
                b.set(x, y, 5, "W")
        for z in range(6, 9):
            b.set(-3, y, z, "W"); b.set(2, y, z, "W")
    for (x, y, z), c in list(b.g.items()):
        if c == "P" and y == 10 and b.get(x, y + 1, z) == ".":
            b.set(x, y + 1, z, "X")
    U = {"S": "SSSS", "g": "SGGS"}
    for y0 in (5, 10):
        b.run_x(-7, -10, y0, sym("SgSgSgSgSS", "g"), U)
        b.run_x(9, -10, y0, sym("SgSgSgSgSS", "S"), U)
        for x in (-10, 10):
            b.run_z(x, -6, y0, "gSgSgSSSgSgSgSS", U)
    h4 = stair(b, 9, 3, 0, "B", 5, rail=False)
    h9 = stair(b, 8, 7, 5, "F", 5, rail=False)
    for y, holes in ((4, h4), (9, h9), (14, ())):
        b.floor(y, -10, 10, -10, 9, corner="S", along_x="S", along_z="S", holes=set(holes))
    for y in (4, 9):                                              # the portico open from the steps to its ceiling
        for x in range(-9, 10):
            for z in (-10, -9, -8):
                if b.get(x, y, z) != "S" or x not in (-7, -4, -2, 2, 4, 7) or z != -10:
                    b.set(x, y, z, ".")
    for x in range(-10, 11):
        for z in (-10, -9, -8):
            if x in (-10, 10):
                for y in range(0, 14):
                    b.set(x, y, z, "S" if not (y in (1, 2, 6, 7, 11, 12) and z == -9) else "G")
    b.roof([("hip", -10, 10, -7, 9, 14, 1), ("z", -8, 8, -10, -7, 14, 1)], wall="S",
           windows={(0, 16, -10), (0, 17, -10), (-1, 16, -10), (1, 16, -10)})
    b.chimney(-7, -6, 7, 7, 14, 22)
    b.chimney(6, 7, 7, 7, 14, 22)
    guard_holes(b, keep={(9, 5, 8), (8, 10, 2)})
    auto_lamps(b, limit=120)
    return b


# ============================================================================ the post office

@design
def postoffice_large():
    """A brick post office with its gable over the door: the public hall and its counter, the sorting room and its
    pigeonholes behind, the postmaster's office, the letter store and the carriers' room upstairs."""
    b = Building("postoffice_large", 8, 8)
    b.header = [
        "The large post office: brick with stone quoins and a stone string course, a gable over the door with a window",
        "in it, the roof running across behind it, a stack at one end; steps and lamp posts at the door.",
        "Ground floor: the public hall (the counter of eight casks across it, the way through in the middle, two clerks'",
        "desks behind it) and through the partition the sorting room (the pigeonholes: casks two high round the walls;",
        "two sorting benches, the post chests, the loading door at the back). The stair up the left wall to the",
        "postmaster's office (desk, books, chest), the letter store (chests, casks two high) and the carriers' room",
        "(two beds, a chest each).",
        "Footprint: 13 wide x 14 deep on the ground (walls 13 x 13, the steps and lamps), 15 x 15 with the eaves; two",
        "storeys and the roof, 17 layers.",
        "Needs: brick and dressed stone, glass, logs and planks.",
    ]
    b.footing(-6, 6, -6, 6)
    for x in (-1, 0, 1):
        b.set(x, -1, -7, "k")
    for x in (-2, 2):
        b.set(x, 0, -7, "P"); b.set(x, 1, -7, "l")
    G = {"S": "SSSS", "Z": "ZZZZ", "g": "ZGGZ", "d": "D.GZ", "8": "8.ZZ"}
    b.run_x(-6, -6, 0, sym("SgZgZZ", "d"), G)
    b.run_x(6, -6, 0, sym("SgZgZZ", "8"), G)
    b.run_z(-6, -5, 0, "gZgZSZZgZgZ", G)                          # z -5..5
    b.run_z(6, -5, 0, "gZgZSZZgZgZ", G)
    b.plan(0, inner(
        "QQQQ.....QQ",                                            # z 5: the pigeonholes
        "...........",
        "Q..TT.CC..Q",
        "Q.........Q",
        "WWW.WWWWWWW",                                            # z 1: the partition
        "...r...r...",
        "...........",
        ".QQQQ.QQQQ.",                                            # z -2: the counter
        "...........",
        "...........",
        "...........",
        width=11), x0=-6, z1=5)
    for (x, y, z), c in list(b.g.items()):
        if c == "Q" and y == 0 and z >= 2:
            b.set(x, 1, z, "Q")
    for y in (1, 2, 3):
        for x in range(-5, 6):
            if not (x == -2 and y == 1):
                b.set(x, y, 1, "W")
    holes = stair(b, -5, -4, 0, "B", 5, rail=False)
    b.floor(4, -6, 6, -6, 6, corner="S", along_x="S", along_z="S", holes=set(holes))
    U = {"S": "SSSS", "Z": "ZZZZ", "g": "ZGGZ"}
    b.run_x(-6, -6, 5, sym("SgZgZZ", "g"), U)
    b.run_x(6, -6, 5, sym("SgZgZZ", "Z"), U)
    b.run_z(-6, -5, 5, "gZgZSZZgZgZ", U)
    b.run_z(6, -5, 5, "gZZZSZZZZgZ", U)
    b.plan(5, inner(
        "CC.QQ.W..].",
        "......W....",
        "......Y...(",
        "......W....",
        "WWWWW.W..].",
        "...........",
        "...........",
        "...........",
        ".......r...",
        "?..........",
        "?.......KK.",
        width=11), x0=-6, z1=5)
    for x in (-2, -1):
        b.set(x, 6, 5, "Q")
    for y in (6, 7, 8):
        for z in range(1, 6):
            if not (z == 3 and y == 6):
                b.set(1, y, z, "W")
        for x in range(-5, 0):
            b.set(x, y, 1, "W")
    b.floor(9, -6, 6, -6, 6, corner="S", along_x="S", along_z="S")
    b.roof([("x", -6, 6, -6, 6, 9, 1), ("z", -4, 4, -6, -2, 9, 1)], wall="Z",
           windows={(0, 10, -6), (0, 11, -6), (0, 12, -6), (-1, 10, -6), (1, 10, -6), (-6, 11, 0), (6, 11, 0)})
    b.chimney(5, 5, 3, 3, 9, 16)
    guard_holes(b, keep={(-5, 5, 1)})
    auto_lamps(b)
    return b


@design
def postoffice_grand():
    """The general post office: three storeys of brick and stone with a tower over the door; the public hall and the
    sorting room, the parcels floor, the postmaster's office and the carriers' dormitory."""
    b = Building("postoffice_grand", 12, 11)
    b.header = [
        "The grand post office: the general post office. Three storeys of brick with stone quoins and string courses",
        "under a hipped roof, a stack at the back; before the middle of the front a tower of brick and stone two storeys",
        "higher than the roof's eaves, the door at its foot, windows up every face, its own hipped roof.",
        "Ground floor: through the tower, the public hall (the counter of twelve casks across it, four clerks' desks",
        "behind it) and through the partition the sorting room (the pigeonholes: casks two high round the walls; four",
        "sorting benches, the post chests, the loading door at the back). The stair climbs at the front corner, one",
        "flight over the other. First floor: the parcels floor (racks of casks two high, chests, three desks, four",
        "benches). Second floor: the postmaster's office (two desks, books, chests), the meeting table, and the",
        "carriers' dormitory along the back (six beds); the tower room over the door, open to the tower's roof.",
        "Footprint: 19 wide x 19 deep on the ground (walls 19 x 15, the tower 5 x 5 before them), 21 x 21 with the",
        "eaves; three storeys, the tower and its roof, 29 layers.",
        "Needs: brick and dressed stone in quantity, glass, logs and planks.",
    ]
    b.footing(-9, 9, -6, 8)
    b.footing(-2, 2, -10, -6)
    # ---- the tower: brick, stone corners and courses, windows up every face, the door at its foot
    for y in range(0, 24):
        course = y in (4, 9, 14, 19)
        for z in range(-10, -5):
            for x in (-2, 2):
                win = z in (-9, -8, -7) and z == -8 and y in (1, 2, 6, 7, 11, 12, 15, 16, 17, 20, 21, 22)
                b.set(x, y, z, "S" if (z == -10 or course) else ("G" if win else "Z"))
        for x in (-1, 0, 1):
            win = x == 0 and y in (6, 7, 11, 12, 15, 16, 17, 20, 21, 22) or (x != 0 and y in (16, 17, 21, 22))
            b.set(x, y, -10, "S" if course else ("G" if win else "Z"))
    b.set(0, 0, -10, "D"); b.set(0, 1, -10, "."); b.set(0, 2, -10, "G")
    # ---- the main block's walls
    G = {"S": "SSSS", "Z": "ZZZZ", "g": "ZGGZ", "8": "8.ZZ", ".": "...S", "o": "..ZZ"}
    b.run_x(-6, -9, 0, sym("SgZgZgZS.", "."), G)
    b.run_x(8, -9, 0, sym("SgZgZgZgZ", "8"), G)
    for x in (-9, 9):
        b.run_z(x, -5, 0, "gZgZgZgZgZgZg", G)                    # z -5..7
    for y0 in (5, 10):
        b.run_x(-6, -9, y0, sym("SgZgZgZSZ", "o"), G)
        b.run_x(8, -9, y0, sym("SgZgZgZZg", "g"), G)
        for x in (-9, 9):
            b.run_z(x, -5, y0, "gZgZgZgZgZgZg", G)
    # ---- the ground floor
    b.plan(0, inner(
        "QQQQQQ.....QQQQQQ",                                      # z 7: the pigeonholes
        ".................",
        "Q..TT..CCC..TT..Q",
        "Q...............Q",
        "Q...............Q",
        ".................",
        "WWWW.WWWWWWW.WWWW",                                      # z 1: the partition
        ".................",
        ".r...r.....r...r.",                                      # z -1: the clerks' desks
        ".................",
        ".QQQQQQ...QQQQQQ.",                                      # z -3: the counter
        ".................",
        ".................",
        width=17), x0=-9, z1=7)
    for (x, y, z), c in list(b.g.items()):
        if c == "Q" and y == 0 and z >= 3:
            b.set(x, 1, z, "Q")
    for y in (1, 2, 3):
        for x in range(-8, 9):
            if not (x in (-4, 4) and y == 1):
                b.set(x, y, 1, "W")
    # ---- the first floor: the parcels floor
    b.plan(5, inner(
        "CCCCCC.....CCCCCC",
        ".................",
        "..QQQQ.....QQQQ..",
        ".................",
        "..QQQQ.....QQQQ..",
        ".................",
        ".................",
        "..?..r....r....r.",
        "..?..............",
        "?.?..TT.....TT...",
        "?.?..............",
        "?.?..............",
        "....K.......K....",
        width=17), x0=-9, z1=7)
    for (x, y, z), c in list(b.g.items()):
        if c == "Q" and y == 5 and z in (3, 5):
            b.set(x, 6, z, "Q")
    # ---- the second floor: the dormitory, the office, the meeting table
    b.plan(10, inner(
        ".................",
        ".B.B.B.....B.B.B.",
        ".................",
        "C...............C",
        ".................",
        ".KKK.r.....r.KKK.",
        ".................",
        ".................",
        "..?..............",
        "..?....<P>.......",
        "..?..............",
        ".................",
        ".................",
        width=17), x0=-9, z1=7)
    b.set(0, 11, -2, "X")
    h4 = stair(b, -8, -1, 0, "F", 5, rail=False)
    h9 = stair(b, -6, -4, 5, "B", 5, rail=False)
    for y, holes in ((4, h4), (9, h9), (14, ())):
        b.floor(y, -9, 9, -6, 8, corner="S", along_x="S", along_z="S", holes=set(holes))
    for y in (4, 9):
        b.floor(y, -2, 2, -10, -6, corner="S", along_x="S", along_z="S")
    b.floor(24, -2, 2, -10, -6, corner="S", along_x="S", along_z="S")
    for x in (-1, 0, 1):                                          # the tower room open up to the tower's roof
        for z in (-9, -8, -7):
            b.set(x, 14, z, ".")
            b.set(x, 19, z, ".")
    b.roof([("hip", -9, 9, -6, 8, 14, 1), ("hip", -2, 2, -10, -6, 24, 1)], wall="Z")
    b.chimney(6, 7, 3, 3, 14, 21)
    guard_holes(b, keep={(-7, 5, -5), (-6, 10, 1)})
    auto_lamps(b, limit=120)
    return b


# ============================================================================ the market

def market_house(b, r, storeys, stalls, upper, piers, house):
    """A market house: an open arcade on stone piers round the stalls at the ground, timber-framed floors over it,
    the stair in a brick stair house in the back right corner (x0..r, z0..r) with its door to the arcade."""
    hx, hz = house
    b.footing(-r, r, -r, r)
    for p in piers:                                               # the piers round the arcade
        for q in (-r, r):
            for (x, z) in ((p, q), (q, p)):
                if not (x >= hx and z >= hz):
                    for y in range(0, 4):
                        b.set(x, y, z, "S")
    for y in range(0, 4):                                         # the stair house
        for x in range(hx, r + 1):
            b.set(x, y, hz, "Z"); b.set(x, y, r, "Z")
        for z in range(hz, r + 1):
            b.set(hx, y, z, "Z"); b.set(r, y, z, "Z")
    b.set(hx + 1, 0, hz, "D"); b.set(hx + 1, 1, hz, ".")
    b.plan(0, stalls, x0=-r, z1=r - 1)
    U = {"L": "LLLL", "W": "WWWW", "g": "WGGW"}
    n = 2 * r + 1
    elev = "".join("L" if (i == 0 or i == n - 1 or (i - r) % 4 == 0) else ("g" if i % 2 else "W") for i in range(n))
    for k in range(1, storeys):
        y0 = 5 * k
        b.run_x(-r, -r, y0, elev, U)
        b.run_x(r, -r, y0, elev, U)
        b.run_z(-r, -r + 1, y0, elev[1:-1], U)
        b.run_z(r, -r + 1, y0, elev[1:-1], U)
        b.plan(y0, upper[k - 1], x0=-r, z1=r - 1)


@design
def market_large():
    """A market house: the stalls in an open arcade on stone piers, the exchange room over them under a pyramid roof."""
    b = Building("market_large", 8, 8)
    b.header = [
        "The large market: a market house. An open arcade of stone piers round the stalls at the ground, a timber-framed",
        "room over it under a pyramid roof, the stair in a brick stair house in the back corner with its door to the",
        "arcade; lamps hung from the beams.",
        "Ground floor: the stalls (four counters of casks, each with room for its tags, the sellers' goods behind them:",
        "chests, hay, casks), the craft stalls (a bench, a furnace, a grindstone, an anvil). Upstairs: the exchange",
        "room (eight tables, a chair either side, the clerks' benches, the market clerk's desk, books and chests).",
        "Footprint: 15 wide x 15 deep on the ground, 17 x 17 with the eaves; two storeys and the roof, 18 layers.",
        "Needs: dressed stone (the piers), brick, logs and planks, glass.",
    ]
    market_house(b, 7, 2, "\n".join("?" + r for r in (
        "CC.yy.QQ.????",
        ".........????",
        ".QQQ.QQQ.????",
        ".........????",
        ".........????",
        ".........????",
        ".........????",
        ".............",
        ".QQQQ...QQQQ.",
        ".............",
        ".T.U.....V.a.",
        ".............",
        "Q...........Q")), [inner(
        "KK.CC.r......",
        "............?",
        ".<P>.<P>.TT.?",
        "............?",
        ".............",
        ".<P>.<P>.<P>.",
        ".............",
        ".............",
        ".<P>.<P>.<P>.",
        ".............",
        ".............",
        ")...........(",
        ".............",
        width=13)], (-7, -3, 3, 7), (3, 0))
    for z in (2, 3, 4, 5):
        b.set(4, 0, z, ")")
    holes = stair(b, 6, 2, 0, "B", 5, rail=False)
    b.floor(4, -7, 7, -7, 7, holes=set(holes))
    for (x, y, z), c in list(b.g.items()):
        if c == "P" and y == 5 and b.get(x, y + 1, z) == ".":
            b.set(x, y + 1, z, "X")
    b.floor(9, -7, 7, -7, 7)
    b.roof([("hip", -7, 7, -7, 7, 9, 1)])
    guard_holes(b, keep={(5, 5, 6)})
    auto_lamps(b, want=9, box=True)
    return b


@design
def market_grand():
    """The market hall: the stalls in an arcade of stone piers, the covered market over them, the exchange over that,
    a glass lantern on the top of the roof."""
    b = Building("market_grand", 12, 11)
    b.header = [
        "The grand market: the market hall. An open arcade of stone piers round the ground floor's stalls, two",
        "timber-framed floors over it, a hipped roof with a glass lantern on its top; the stair in a brick stair house in",
        "the back corner, one flight over the other; lamps hung from the beams.",
        "Ground floor: the stalls (six rows of counters of casks, each with room for its tags, the sellers' goods behind",
        "them: chests, hay, casks), the craft stalls (three benches, a furnace, a grindstone, an anvil). First floor: the",
        "covered market (more rows of counters, six benches, a wall of chests). Second floor: the exchange (fifteen",
        "tables, a chair either side, the clerks' benches, the market clerk's desk, books and chests).",
        "Footprint: 21 wide x 21 deep on the ground, 23 x 23 with the eaves; three storeys, the roof and its lantern,",
        "28 layers.",
        "Needs: dressed stone (the piers), brick, logs and planks in quantity, glass.",
    ]
    market_house(b, 10, 3, inner(
        "CCC.yy.QQQ.yy.C????",
        "...............????",
        ".QQQQ.QQQQ.QQQ.????",
        "...............????",
        "...............????",
        "...............????",
        "...............????",
        "...............????",
        ".QQQQQ..QQQ..QQ....",
        "...................",
        "...................",
        ".QQQQQ..QQQ..QQQQQ.",
        "...................",
        ".T.U..T.....V.a.T..",
        "...................",
        ".QQQQQ..QQQ..QQQQQ.",
        "...................",
        "...................",
        "QQ...............QQ",
        width=19), [inner(
        "CCCCC.CCCCC.CCC....",
        "................." + "?.",
        ".QQQQ.QQQQ.QQQ..." + "??",
        "................." + "??",
        ".TT.TT.TT........" + "??",
        "................." + "?.",
        "...................",
        "...................",
        ".QQQQQ..QQQ..QQQQQ.",
        "...................",
        "...................",
        ".QQQQQ..QQQ..QQQQQ.",
        "...................",
        "...................",
        ")" + "." * 17 + "(",
        ".QQQQQ..QQQ..QQQQQ.",
        "...................",
        "...................",
        "...................",
        width=19), inner(
        "KKK.CC.r...........",
        "...................",
        ".<P>.<P>.<P>....." + "?.",
        "................." + "?.",
        "................." + "?.",
        ".<P>.<P>.<P>.<P>...",
        "...................",
        "...................",
        ".<P>.<P>.<P>.<P>...",
        "...................",
        "...................",
        ".<P>.<P>.<P>.<P>...",
        "...................",
        "...................",
        ".TT.............TT.",
        "...................",
        "...................",
        "...................",
        ")" + "." * 17 + "(",
        width=19)], (-10, -6, -2, 2, 6, 10), (6, 2))
    h4 = stair(b, 9, 4, 0, "B", 5, rail=False)
    h9 = stair(b, 8, 8, 5, "F", 5, rail=False)
    for y, holes in ((4, h4), (9, h9), (14, ())):
        b.floor(y, -10, 10, -10, 10, holes=set(holes))
    for (x, y, z), c in list(b.g.items()):
        if c == "P" and y == 10 and b.get(x, y + 1, z) == ".":
            b.set(x, y + 1, z, "X")
    b.roof([("hip", -10, 10, -10, 10, 14, 1, None, 23)])
    for x in (-1, 0, 1):                                          # the lantern on the top
        for z in (-1, 0, 1):
            b.set(x, 24, z, "O")
    b.set(0, 25, 0, "O")
    b.roof([("hip", -1, 1, -1, 1, 25, 0)])
    guard_holes(b, keep={(9, 5, 9), (8, 10, 3), (7, 10, 4), (9, 10, 4)})
    auto_lamps(b, want=9, limit=200, box=True)
    return b


# ============================================================================ the trading post

def log_walls(b, x0, x1, z0, z1, y0, front, back, side):
    """A storey of log walls (y0..y0+3) round x0..x1, z0..z1: logs laid along each wall, upright posts at the corners;
    `front`, `back` and `side` are the window/door marks along each (one character a place between the corners:
    '-' log, 'g' window, 'd' door, '8' back door)."""
    def col(c, lay):
        # a log at the foot and the head of each run, boards between: lighter than logs all the way up
        return {"-": lay + "WW" + lay, "g": lay + "GG" + lay, "d": "D." + lay + lay, "8": "8." + lay + lay}[c]
    for i, c in enumerate(front):
        for k, ch in enumerate(col(c, "-")):
            b.set(x0 + 1 + i, y0 + k, z0, ch)
    for i, c in enumerate(back):
        for k, ch in enumerate(col(c, "-")):
            b.set(x0 + 1 + i, y0 + k, z1, ch)
    for x in (x0, x1):
        for i, c in enumerate(side):
            for k, ch in enumerate(col(c, "|")):
                b.set(x, y0 + k, z0 + 1 + i, ch)
    for x in (x0, x1):
        for z in (z0, z1):
            for y in range(y0, y0 + 4):
                b.set(x, y, z, "L")


@design
def tradingpost_large():
    """A log trading house: the trading counter, the trader's desks and the goods store; the trader's room, the
    ledger room and the goods loft upstairs."""
    b = Building("tradingpost_large", 8, 8)
    b.header = [
        "The large trading post: a trading house of logs and boards (a log at the foot and the head of every run of",
        "boards) on a stone footing, upright logs at the corners, boarded gables with windows, a gabled porch on two",
        "posts at the door with a lamp under it, a steep roof with a stack at the end.",
        "Ground floor: the trading floor (the counter of six casks across it with room for their tags, two traders'",
        "desks behind it with the trading books) and through the partition the goods store (chests round the walls,",
        "casks two high, the back door). The stair up the right wall to the trader's room (bed, chest), the ledger room",
        "(desk, books, chests) and the goods loft (chests, casks two high).",
        "Footprint: 13 wide x 14 deep on the ground (walls 13 x 12, the porch before them), 15 x 15 with the eaves; two",
        "storeys and the roof, 17 layers.",
        "Needs: logs in quantity, stone (the footing), glass, planks.",
    ]
    b.footing(-6, 6, -5, 6)
    porch(b, -7, 2)
    log_walls(b, -6, 6, -5, 6, 0, "-g-g--d--g-g-", "-g-g--8--g-g-", "g-g--g-g-g")
    b.plan(0, inner(
        "CCCC...CCCC",                                            # z 5: the goods store
        "...........",
        ").QQ...QQ.(",
        "...........",
        "WWWW.WWWWWW",                                            # z 1: the partition
        "...........",
        "..r....r...",
        "...........",
        ".QQQ..QQQ..",                                            # z -3: the counter
        "...........",
        width=11), x0=-6, z1=5)
    for x in (-3, -2, 2, 3):
        b.set(x, 1, 3, "Q")
    for y in (1, 2, 3):
        for x in range(-5, 6):
            if not (x == -1 and y == 1):
                b.set(x, y, 1, "W")
    holes = stair(b, 5, 0, 0, "F", 5, rail=False)
    b.floor(4, -6, 6, -5, 6, holes=set(holes))
    log_walls(b, -6, 6, -5, 6, 5, "-g-g--g--g-g-", "-g-g-----g-g-", "g-g--g-g-g")
    b.plan(5, inner(
        "CC.QQ.W..].",
        "......W....",
        "......Y...(",
        "......W....",
        "WWWWWWW....",
        "...........",
        "...........",
        ".r.........",
        "...........",
        "KK.........",
        width=11), x0=-6, z1=5)
    for x in (-2, -1):
        b.set(x, 6, 5, "Q")
    for y in (6, 7, 8):
        for z in range(1, 6):
            if not (z == 3 and y == 6):
                b.set(1, y, z, "W")
        for x in range(-5, 1):
            b.set(x, y, 1, "W")
    b.floor(9, -6, 6, -5, 6)
    b.roof([("x", -6, 6, -5, 6, 9, 1)], wall="W", windows={(-6, 11, 0), (6, 11, 0), (-6, 11, 1), (6, 11, 1), (-6, 10, -2),
                                                         (6, 10, -2), (-6, 10, 3), (6, 10, 3)})
    b.set(-7, -1, 3, "F")
    b.chimney(-7, -7, 3, 3, 0, 16)
    guard_holes(b, keep={(5, 5, -5)})
    auto_lamps(b)
    return b


@design
def tradingpost_grand():
    """The trading house: a stone ground storey and two storeys of logs over it; the trading floor and the goods
    store, the counting house, the traders' lodgings."""
    b = Building("tradingpost_grand", 12, 11)
    b.header = [
        "The grand trading post: the trading house. A ground storey of dressed stone, two storeys of logs and boards",
        "over it (a log at the foot and head of each run) with upright logs at the corners, a steep roof with a gable over the door, a gabled porch on",
        "two posts with a lamp under it, the stack up the back wall.",
        "Ground floor: the trading floor (two counters of casks across it, every one with room for its tags, four",
        "traders' desks behind them with the trading books) and through the partition the goods store (chests round the",
        "walls, racks of casks two high, the back door). The stair climbs in the back corner, one flight over the other.",
        "First floor: the counting house (six desks, four tables with a chair either side, books, chests). Second floor:",
        "the traders' lodgings (five beds, chests) and their sitting room (two tables, a desk, books).",
        "Footprint: 19 wide x 19 deep on the ground (walls 19 x 17, the porch, the stack), 21 x 19 with the eaves; three",
        "storeys and the roof, 25 layers.",
        "Needs: logs in quantity, dressed stone, glass, planks.",
    ]
    b.footing(-9, 9, -8, 8)
    porch(b, -10, 2)
    G = {"S": "SSSS", "g": "SGGS", "d": "D.SS", "8": "8.SS"}
    b.run_x(-8, -9, 0, sym("SgSgSgSgS", "d"), G)
    b.run_x(8, -9, 0, sym("SgSgSgSgS", "8"), G)
    for x in (-9, 9):
        b.run_z(x, -7, 0, "gSgSgSgSgSgSgSg", G)                   # z -7..7
    for y0 in (5, 10):
        log_walls(b, -9, 9, -8, 8, y0, "-g-g-g-g-g-g-g-g-", "g-g-g-g-g-g-g-g-g", "g-g-g-g-g-g-g-g")
    b.plan(0, inner(
        "CCCCCC...CCCC....",                                      # z 7: the goods store
        "................?",
        ".QQQ.QQQ.QQQ....?",
        "................?",
        ".QQQ.QQQ.QQQ....?",
        "................?",
        "WWWW.WWWWWWW.WW..",                                      # z 1: the partition
        ".r...r.....r...r.",
        ".................",
        ".QQQQQQ...QQQQQQ.",                                      # z -2: the back counter
        ".................",
        ".................",
        ".QQQQQQ...QQQQQQ.",                                      # z -5: the front counter
        ".................",
        ".................",
        width=17), x0=-9, z1=7)
    for (x, y, z), c in list(b.g.items()):
        if c == "Q" and y == 0 and z in (3, 5):
            b.set(x, 1, z, "Q")
    for y in (1, 2, 3):
        for x in range(-8, 7):
            if not (x in (-4, 4) and y == 1):
                b.set(x, y, 1, "W")
    b.plan(5, inner(
        "KKKK.CCCC.CCCC...",
        "..............." + "?.",
        "..r...r...r...." + "??",
        "..............." + "??",
        "..r...r...r...." + "??",
        "..............." + "?.",
        ".................",
        ".<P>.<P>.<P>.<P>.",
        ".................",
        ".................",
        ".<P>.<P>.<P>.<P>.",
        ".................",
        ".................",
        ")" + "." * 15 + "(",
        ".................",
        width=17), x0=-9, z1=7)
    b.plan(10, inner(
        ".................",
        ".B.B.B.B.B.......",
        "..............." + "?.",
        "C.C.C.C........" + "?.",
        "..............." + "?.",
        ".................",
        ".................",
        ".................",
        ".................",
        ".<P>.<P>.........",
        ".................",
        ".................",
        "KKK.r............",
        ".................",
        ".................",
        width=17), x0=-9, z1=7)
    h4 = stair(b, 8, 2, 0, "B", 5, rail=False)
    h9 = stair(b, 7, 6, 5, "F", 5, rail=False)
    for y, holes in ((4, h4), (9, h9), (14, ())):
        b.floor(y, -9, 9, -8, 8, holes=set(holes))
    for (x, y, z), c in list(b.g.items()):
        if c == "P" and y in (5, 10) and b.get(x, y + 1, z) == ".":
            b.set(x, y + 1, z, "X")
    b.roof([("x", -9, 9, -8, 8, 14, 1), ("z", -2, 2, -8, -5, 14, 1)], wall="W",
           windows={(0, 15, -8), (0, 16, -8), (-9, 16, 0), (9, 16, 0)})
    for x in (-5, -4):
        b.set(x, -1, 9, "F")
    b.chimney(-5, -4, 9, 9, 0, 24)
    guard_holes(b, keep={(8, 5, 7), (7, 10, 1), (6, 10, 2), (8, 10, 2)})
    auto_lamps(b, limit=120)
    return b


# ============================================================================ the auction house

@design
def auction_large():
    """A stone and timber auction house, its gable to the street: the sale room with the rostrum and the lots, the
    viewing room, the lot store and the auctioneer's office upstairs."""
    b = Building("auction_large", 8, 8)
    b.header = [
        "The large auction house: a ground storey of dressed stone with tall windows, a timber-framed storey over it,",
        "the steep roof running back from the gable over the door with a window in it; steps and lamp posts at the door.",
        "Ground floor: the sale room (the auctioneer's rostrum at the back between two clerks' desks, the lots waiting",
        "in casks two high along the back wall and down one side, six tables with a chair either side for the",
        "bidders), the back door. The stair up the left wall to the viewing room (four tables, chairs, chests), the lot",
        "store (chests, casks two high) and the auctioneer's office (desk, books).",
        "Footprint: 13 wide x 14 deep on the ground (walls 13 x 13, the steps and lamps), 15 x 15 with the eaves; two",
        "storeys and the roof, 18 layers.",
        "Needs: dressed stone, logs and planks, glass.",
    ]
    b.footing(-6, 6, -6, 6)
    for x in (-1, 0, 1):
        b.set(x, -1, -7, "k")
    for x in (-2, 2):
        b.set(x, 0, -7, "P"); b.set(x, 1, -7, "l")
    G = {"S": "SSSS", "g": "SGGS", "d": "D.GS", "8": "8.SS"}
    b.run_x(-6, -6, 0, sym("SgSgSS", "d"), G)
    b.run_x(6, -6, 0, sym("SgSgSS", "8"), G)
    for x in (-6, 6):
        b.run_z(x, -5, 0, "gSgSgSgSgSg", G)                       # z -5..5
    b.plan(0, inner(
        "QQQQ...QQQQ",                                            # z 5: the lots
        "...r.r.r...",                                            # z 4: the rostrum and the clerks
        "...........",
        ".<P>...<P>.",
        "...........",
        "?<P>...<P>.",
        "?.........Q",
        "?<P>...<P>.",
        "?.........Q",
        "?.........Q",
        "...........",
        width=11), x0=-6, z1=5)
    for x in (-5, -4, -3, -2, 2, 3, 4, 5):
        b.set(x, 1, 5, "Q")
    holes = stair(b, -5, -4, 0, "B", 5, rail=False)
    b.floor(4, -6, 6, -6, 6, holes=set(holes))
    U = {"L": "LLLL", "W": "WWWW", "g": "WGGW"}
    b.run_x(-6, -6, 5, sym("LggLgg", "L"), U)
    b.run_x(6, -6, 5, sym("LggLgg", "L"), U)
    for x in (-6, 6):
        b.run_z(x, -5, 5, "gWgLgWgLgWg", U)
    b.plan(5, inner(
        "CC.QQ.W.KKK",
        "......W....",
        "......Y..r.",
        "......W....",
        "......WWWWW",
        "...........",
        "?.<P>.<P>..",
        "?..........",
        "?.<P>.<P>..",
        "...........",
        ")........(.",
        width=11), x0=-6, z1=5)
    for x in (-2, -1):
        b.set(x, 6, 5, "Q")
    for y in (6, 7, 8):
        for z in range(1, 6):
            if not (z == 3 and y == 6):
                b.set(1, y, z, "W")
        for x in range(2, 6):
            b.set(x, y, 1, "W")
    for (x, y, z), c in list(b.g.items()):
        if c == "P" and y in (0, 5) and b.get(x, y + 1, z) == "." and z > -7:
            b.set(x, y + 1, z, "X")
    b.floor(9, -6, 6, -6, 6)
    b.roof([("z", -6, 6, -6, 6, 9, 1)], wall="W", windows={(0, 10, -6), (0, 11, -6), (0, 12, -6)})
    b.chimney(4, 4, 6, 6, 9, 16)
    guard_holes(b, keep={(-5, 5, 1), (-4, 5, 0)})
    auto_lamps(b)
    return b


@design
def auction_grand():
    """The auction rooms: three storeys of stone and brick under a hipped roof with a gable over the door; the great
    sale room, the small sale room and the lot store, the offices."""
    b = Building("auction_grand", 12, 11)
    b.header = [
        "The grand auction house: the auction rooms. A ground storey of dressed stone with tall windows, two storeys of",
        "brick with stone quoins and string courses over it, a hipped roof with a gable over the door and a stack at the",
        "back; steps and lamp posts at the door.",
        "Ground floor: the great sale room (the rostrum between four clerks' desks at the back, twelve tables with a",
        "chair either side for the bidders) and, through the partition, the lots waiting in racks of casks two high and",
        "chests, the back door. The stair climbs in the back corner, one flight over the other. First floor: the small",
        "sale room (rostrum, two desks, eight tables) and the lot store (racks of casks two high, chests). Second floor:",
        "the auctioneer's and the clerks' offices (four desks, books, chests), the viewing room (tables, chairs).",
        "Footprint: 19 wide x 18 deep on the ground (walls 19 x 17, the steps and lamps), 21 x 19 with the eaves;",
        "three storeys and the roof, 23 layers.",
        "Needs: dressed stone and brick in quantity, glass, logs and planks.",
    ]
    b.footing(-9, 9, -8, 8)
    for x in (-1, 0, 1):
        b.set(x, -1, -9, "k")
    for x in (-2, 2):
        b.set(x, 0, -9, "P"); b.set(x, 1, -9, "l")
    G = {"S": "SSSS", "g": "SGGG", "d": "D.GS", "8": "8.SS", "Q": "SSSS", "Z": "ZZZZ", "w": "ZGGZ"}
    b.run_x(-8, -9, 0, sym("SgSgSgSgS", "d"), G)
    b.run_x(8, -9, 0, sym("SgSgSgSgS", "8"), G)
    for x in (-9, 9):
        b.run_z(x, -7, 0, "gSgSgSgSgSgSgSg", G)                   # z -7..7
    for y0 in (5, 10):
        b.run_x(-8, -9, y0, sym("QwZwZwZwZ", "w"), G)
        b.run_x(8, -9, y0, sym("QwZwZwZwZ", "Z"), G)
        for x in (-9, 9):
            b.run_z(x, -7, y0, "wZwZwZwZwZwZwZw", G)
    b.plan(0, inner(
        "CCCCCC...CCCC....",                                      # z 7: the lots
        "................?",
        ".QQQ.QQQ.QQQ....?",
        "................?",
        ".QQQ.QQQ.QQQ....?",
        "................?",
        "WWWW.WWWWWWW.WW..",                                      # z 1: the partition
        "....r.r.r.r......",                                      # z 0: the rostrum, the clerks
        ".................",
        ".<P>.<P>.<P>.<P>.",
        ".................",
        ".<P>.<P>.<P>.<P>.",
        ".................",
        ".<P>.<P>.<P>.<P>.",
        ".................",
        width=17), x0=-9, z1=7)
    for (x, y, z), c in list(b.g.items()):
        if c == "Q" and y == 0 and z in (3, 5):
            b.set(x, 1, z, "Q")
    for y in (1, 2, 3):
        for x in range(-8, 7):
            if not (x in (-4, 4) and y == 1):
                b.set(x, y, 1, "W")
    b.plan(5, inner(
        "CCCC.QQQQ.CCCC...",
        "..............." + "?.",
        ".QQQ.QQQ.QQQ..." + "??",
        "..............." + "??",
        ".QQQ.QQQ.QQQ..." + "??",
        "..............." + "?.",
        "WWWW.WWWWWWW.WW..",
        ".....r.r.r.......",
        ".................",
        ".<P>.<P>.<P>.<P>.",
        ".................",
        ".<P>.<P>.<P>.<P>.",
        ".................",
        ".................",
        ".................",
        width=17), x0=-9, z1=7)
    for (x, y, z), c in list(b.g.items()):
        if c == "Q" and y == 5 and z in (3, 5):
            b.set(x, 6, z, "Q")
    for y in (6, 7, 8):
        for x in range(-8, 7):
            if not (x in (-4, 4) and y == 6):
                b.set(x, y, 1, "W")
    b.plan(10, inner(
        "KKK.r.W.r.W.r....",
        "......W...W......",
        ").....W...W....?.",
        "WW8WWWWW8WWW8W.?.",
        "...............?.",
        ".................",
        ".................",
        ".<P>.<P>.<P>.....",
        ".................",
        ".<P>.<P>.<P>.....",
        ".................",
        "KKK..r...........",
        ".................",
        ".................",
        ".................",
        width=17), x0=-9, z1=7)
    for y in (11, 12, 13):
        for x in range(-8, 6):
            if not (x in (-6, 0, 4) and y == 11):
                b.set(x, y, 4, "W")
        for z in range(5, 8):
            b.set(-2, y, z, "W"); b.set(2, y, z, "W")
    h4 = stair(b, 8, 2, 0, "B", 5, rail=False)
    h9 = stair(b, 7, 6, 5, "F", 5, rail=False)
    for y, holes in ((4, h4), (9, h9), (14, ())):
        b.floor(y, -9, 9, -8, 8, corner="S", along_x="S", along_z="S", holes=set(holes))
    for (x, y, z), c in list(b.g.items()):
        if c == "P" and y in (0, 5, 10) and b.get(x, y + 1, z) == "." and z > -9:
            b.set(x, y + 1, z, "X")
    b.roof([("hip", -9, 9, -8, 8, 14, 1), ("z", -3, 3, -8, -5, 14, 1)], wall="Z",
           windows={(0, 15, -8), (0, 16, -8), (-1, 15, -8), (1, 15, -8)})
    b.chimney(-5, -4, 7, 7, 14, 22)
    guard_holes(b, keep={(8, 5, 7), (7, 10, 1), (6, 10, 2), (8, 10, 2)})
    auto_lamps(b, limit=120)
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
    if os.environ.get("PYTHONHASHSEED") != "0":                   # the same drawings every run (the lamps' search
        os.environ["PYTHONHASHSEED"] = "0"                        # breaks ties in set order)
        os.execv(sys.executable, [sys.executable] + sys.argv)
    main(sys.argv[1:])
